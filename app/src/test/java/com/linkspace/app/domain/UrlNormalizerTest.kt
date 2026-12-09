package com.linkspace.app.domain

import com.linkspace.app.domain.share.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UrlNormalizerTest {
    private fun n(s: String) = UrlNormalizer.normalize(s)

    @Test fun lowercasesHost_dropsFragmentAndDefaultPort() {
        assertEquals("https://example.com/Path", n("HTTPS://Example.COM:443/Path#section")?.url)
    }

    @Test fun stripsTrackingParams_keepsRealOnes() {
        assertEquals("https://example.com/a?id=5", n("https://example.com/a?utm_source=x&id=5&fbclid=abc")?.url)
    }

    @Test fun emptyPathAndSlashAreTheSame() {
        assertEquals(n("https://example.com")?.dedupeKey, n("http://www.example.com/")?.dedupeKey)
    }

    @Test fun differentQueries_areDifferentPages() {
        assertNotEquals(n("https://example.com/a?id=1")?.dedupeKey, n("https://example.com/a?id=2")?.dedupeKey)
    }

    @Test fun youtubeShortAndLongLinksMatch() {
        val short = n("https://youtu.be/dQw4w9WgXcQ?si=tracking")
        val long = n("https://www.youtube.com/watch?v=dQw4w9WgXcQ&feature=share")
        assertEquals(short?.dedupeKey, long?.dedupeKey)
    }

    @Test fun addsHttpsToBareDomain() {
        assertEquals("https://example.com/x", n("example.com/x")?.url)
    }

    @Test fun rejectsBadInput() {
        listOf("", "   ", "not a url", "ftp://example.com", "javascript:alert(1)", "https://user:pw@example.com", "https://localhost", "https://", "file:///etc/passwd")
            .forEach { assertNull("should reject: $it", n(it)) }
    }

    @Test fun findUrl_trimsPunctuation() {
        assertEquals("https://example.com/a", UrlNormalizer.findUrl("see https://example.com/a, thanks"))
        assertEquals("https://example.com/a", UrlNormalizer.findUrl("(https://example.com/a)"))
        assertNull(UrlNormalizer.findUrl("no link here"))
    }

    @Test fun ipLiteralIsStillSavableAsBookmark() {
        assertNotNull(n("http://192.168.1.1/admin"))
    }
}
