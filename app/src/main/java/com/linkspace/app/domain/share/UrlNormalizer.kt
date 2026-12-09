package com.linkspace.app.domain.share

import java.net.URI
import java.net.URISyntaxException

/** Cleans and validates web URLs. Pure Kotlin so it is unit-testable. */
object UrlNormalizer {
    /**
     * @property url cleaned URL that is stored and shown.
     * @property dedupeKey equal for URLs that point to the same page (scheme, "www.", tracking and fragment ignored).
     */
    data class Normalized(val url: String, val dedupeKey: String, val host: String)

    private val urlInText = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val bareDomain = Regex("""^[a-z0-9-]+(\.[a-z0-9-]+)+(:\d+)?([/?#].*)?$""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '>')

    private val trackingParams = setOf("fbclid", "gclid", "igshid", "mc_cid", "mc_eid", "msclkid", "yclid")
    private val youtubeNoiseParams = setOf("si", "feature", "pp")

    /** First http(s) URL inside shared text, without trailing sentence punctuation. */
    fun findUrl(text: String): String? =
        urlInText.find(text)?.value?.trimEnd(*trailingPunctuation)?.takeIf { it.isNotEmpty() }

    fun normalize(input: String): Normalized? {
        val raw = input.trim()
        if (raw.isEmpty() || raw.length > MAX_URL_LENGTH || raw.any { it.isWhitespace() }) return null
        val withScheme = when {
            raw.contains("://") -> raw
            bareDomain.matches(raw) -> "https://$raw"
            else -> return null
        }
        val uri = try {
            URI(withScheme)
        } catch (_: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.userInfo != null) return null
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        if (host.isEmpty() || host.length > 253 || !host.contains('.')) return null

        val defaultPort = if (scheme == "https") 443 else 80
        val port = uri.port.takeIf { it != -1 && it != defaultPort }
        val path = (uri.rawPath ?: "").let { if (it == "/") "" else it }
        val isYoutube = SourceClassifier.isYoutubeHost(host)
        val query = cleanQuery(uri.rawQuery, isYoutube)

        val url = buildString {
            append(scheme).append("://").append(host)
            if (port != null) append(':').append(port)
            append(path)
            if (query != null) append('?').append(query)
        }
        return Normalized(url = url, dedupeKey = dedupeKey(host, port, path, query, isYoutube), host = host)
    }

    private fun cleanQuery(rawQuery: String?, isYoutube: Boolean): String? {
        if (rawQuery.isNullOrEmpty()) return null
        val kept = rawQuery.split('&').filter { part ->
            val name = part.substringBefore('=').lowercase()
            name.isNotEmpty() &&
                !name.startsWith("utm_") &&
                name !in trackingParams &&
                !(isYoutube && name in youtubeNoiseParams)
        }
        return kept.joinToString("&").ifEmpty { null }
    }

    private fun dedupeKey(host: String, port: Int?, path: String, query: String?, isYoutube: Boolean): String {
        val bareHost = host.removePrefix("www.")
        if (isYoutube) {
            val id = when {
                bareHost == "youtu.be" -> path.trim('/').substringBefore('/')
                path == "/watch" -> queryParam(query, "v")
                else -> null
            }
            if (!id.isNullOrEmpty()) return "youtube.com/watch?v=$id"
        }
        val sortedQuery = query?.split('&')?.sorted()?.joinToString("&")
        return buildString {
            append(bareHost)
            if (port != null) append(':').append(port)
            append(path.trimEnd('/'))
            if (sortedQuery != null) append('?').append(sortedQuery)
        }
    }

    private fun queryParam(query: String?, name: String): String? =
        query?.split('&')?.firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")

    private const val MAX_URL_LENGTH = 2048
}
