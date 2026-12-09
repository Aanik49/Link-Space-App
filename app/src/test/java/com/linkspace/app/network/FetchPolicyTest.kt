package com.linkspace.app.network

import com.linkspace.app.data.network.FetchPolicy
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FetchPolicyTest {
    private fun check(url: String) = FetchPolicy.check(url.toHttpUrl())

    @Test fun allowsNormalHttpsSites() {
        assertNull(check("https://example.com/page?x=1"))
        assertNull(check("https://www.youtube.com/watch?v=abc"))
        assertNull(check("https://8.8.8.8/"))
    }

    @Test fun blocksPlainHttp() = assertNotNull(check("http://example.com/"))

    @Test fun blocksOtherPorts() = assertNotNull(check("https://example.com:8443/"))

    @Test fun blocksLocalNames() {
        listOf(
            "https://localhost/", "https://app.localhost/", "https://printer.local/", "https://db.internal/",
            "https://router.lan/", "https://intranet/", "https://nas.home.arpa/",
        ).forEach { assertNotNull("should block $it", check(it)) }
    }

    @Test fun blocksIpLiterals() {
        listOf(
            "https://127.0.0.1/", "https://10.1.2.3/", "https://169.254.169.254/latest/meta-data",
            "https://192.168.1.1/", "https://[::1]/", "https://[fd00::1]/", "https://[::ffff:127.0.0.1]/",
        ).forEach { assertNotNull("should block $it", check(it)) }
    }

    @Test fun blocksCredentialsInUrl() = assertNotNull(check("https://user:pw@example.com/"))
}
