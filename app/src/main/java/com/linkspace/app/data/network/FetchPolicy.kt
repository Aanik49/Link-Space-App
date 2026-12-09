package com.linkspace.app.data.network

import okhttp3.HttpUrl
import java.net.InetAddress

/** Rules every remote request must pass, including each redirect hop. */
object FetchPolicy {
    private val blockedSuffixes = listOf(
        ".localhost", ".local", ".internal", ".lan", ".home", ".corp", ".intranet", ".private", ".home.arpa",
    )
    private val ipv4Literal = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** @return null when allowed, otherwise a short reason. */
    fun check(url: HttpUrl): String? {
        if (!url.isHttps) return "https required"
        if (url.port != 443) return "port not allowed"
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return "credentials in url"
        val host = url.host.lowercase().trimEnd('.')
        if (host == "localhost" || blockedSuffixes.any { host.endsWith(it) }) return "local host name"
        val isLiteral = host.contains(':') || ipv4Literal.matches(host)
        if (isLiteral) {
            val address = try {
                InetAddress.getByName(host) // literal only, never does DNS
            } catch (_: Exception) {
                return "bad address"
            }
            return if (IpGuard.isPublic(address)) null else "non-public address"
        }
        // A name without a dot is an intranet name. Real names are checked again at connect time by GuardedDns.
        if (!host.contains('.')) return "single-label host"
        return null
    }
}
