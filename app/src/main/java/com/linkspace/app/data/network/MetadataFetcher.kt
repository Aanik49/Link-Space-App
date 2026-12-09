package com.linkspace.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface FetchResult {
    data class Success(val metadata: PageMetadata) : FetchResult
    /** Worth trying again later: offline, timeout, server busy. */
    data class Transient(val reason: String) : FetchResult
    /** Retrying will not help: blocked address, not a web page, client error. */
    data class Permanent(val reason: String) : FetchResult
}

@Singleton
class MetadataFetcher @Inject constructor(private val client: OkHttpClient) {

    suspend fun fetch(rawUrl: String): FetchResult = withContext(Dispatchers.IO) {
        val start = rawUrl.toHttpUrlOrNull() ?: return@withContext FetchResult.Permanent("malformed url")
        // Metadata is only ever requested over HTTPS, so an http link is tried as https.
        val https = when {
            start.isHttps -> start
            start.port == 80 -> start.newBuilder().scheme("https").port(443).build()
            else -> return@withContext FetchResult.Permanent("port not allowed")
        }
        try {
            if (isYoutube(https.host)) fetchYoutube(rawUrl) else fetchHtml(https)
        } catch (e: BlockedRequestException) {
            FetchResult.Permanent(e.message ?: "blocked")
        } catch (e: IOException) {
            FetchResult.Transient(e.javaClass.simpleName)
        }
    }

    private suspend fun fetchHtml(first: HttpUrl): FetchResult {
        var url = first
        repeat(MAX_REDIRECTS + 1) {
            FetchPolicy.check(url)?.let { return FetchResult.Permanent(it) }
            if (url.host in CONSENT_HOSTS) return FetchResult.Permanent("consent page")
            val request = Request.Builder().url(url)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "en")
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(request).await().use { response ->
                when {
                    response.isRedirect -> {
                        val next = response.header("Location")?.let { url.resolve(it) }
                            ?: return FetchResult.Permanent("bad redirect")
                        url = next
                    }
                    response.isSuccessful -> {
                        val type = response.header("Content-Type").orEmpty().lowercase()
                        if (!type.contains("html")) return FetchResult.Permanent("not a web page")
                        val bytes = readLimited(response, MAX_HTML_BYTES)
                        val charset = response.body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                        val meta = HtmlMetadataParser.parse(String(bytes, charset), url)
                        return FetchResult.Success(meta)
                    }
                    else -> return statusFailure(response.code)
                }
            }
        }
        return FetchResult.Permanent("too many redirects")
    }

    /** YouTube serves a consent page to plain requests in some regions; oEmbed does not. */
    private suspend fun fetchYoutube(originalUrl: String): FetchResult {
        val endpoint = "https://www.youtube.com/oembed".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("url", originalUrl)
            .addQueryParameter("format", "json")
            .build()
        FetchPolicy.check(endpoint)?.let { return FetchResult.Permanent(it) }
        val request = Request.Builder().url(endpoint).header("Accept", "application/json").header("User-Agent", USER_AGENT).build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) return statusFailure(response.code)
            val json = try {
                JSONObject(String(readLimited(response, MAX_JSON_BYTES), Charsets.UTF_8))
            } catch (_: Exception) {
                return FetchResult.Permanent("bad json")
            }
            val image = json.optString("thumbnail_url").takeIf { it.startsWith("https://") }
            return FetchResult.Success(
                PageMetadata(
                    title = json.optString("title").let(HtmlMetadataParser::tidy).takeIf { it.isNotEmpty() },
                    description = json.optString("author_name").let(HtmlMetadataParser::tidy).takeIf { it.isNotEmpty() },
                    imageUrl = image,
                    siteName = "YouTube",
                ),
            )
        }
    }

    private fun statusFailure(code: Int): FetchResult =
        if (code == 408 || code == 429 || code >= 500) FetchResult.Transient("http $code")
        else FetchResult.Permanent("http $code")

    /** Reads at most [limit] bytes, then stops. A huge or endless body cannot fill memory. */
    private fun readLimited(response: Response, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        response.body.byteStream().use { stream ->
            while (out.size() < limit) {
                val n = stream.read(buffer, 0, minOf(buffer.size, limit - out.size()))
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        }
        return out.toByteArray()
    }

    private fun isYoutube(host: String) =
        host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")

    private companion object {
        const val MAX_REDIRECTS = 5
        const val MAX_HTML_BYTES = 512 * 1024
        const val MAX_JSON_BYTES = 64 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) LinkSpace/0.2"
        val CONSENT_HOSTS = setOf("consent.youtube.com", "consent.google.com")
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}
