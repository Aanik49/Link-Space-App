package com.linkspace.app.data.network

import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class BlockedRequestException(message: String) : IOException(message)

/**
 * Keeps only public addresses. Because OkHttp connects to the list we return,
 * a DNS answer cannot be swapped for an internal address after the check.
 */
class GuardedDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val all = delegate.lookup(hostname)
        val allowed = all.filter(IpGuard::isPublic)
        if (allowed.isEmpty()) {
            if (all.isEmpty()) throw UnknownHostException(hostname)
            throw BlockedRequestException("non-public address")
        }
        return allowed
    }
}

/** Runs on every network hop, so redirects cannot leave HTTPS or reach a blocked host. */
private object PolicyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        FetchPolicy.check(chain.request().url)?.let { throw BlockedRequestException(it) }
        return chain.proceed(chain.request())
    }
}

object SafeHttp {
    fun newClient(): OkHttpClient = OkHttpClient.Builder()
        .dns(GuardedDns())
        .addNetworkInterceptor(PolicyInterceptor)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        // Redirects are followed by hand in MetadataFetcher so each hop is checked and counted.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}
