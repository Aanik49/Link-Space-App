package com.linkspace.app.domain

import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.share.ShareTextParser
import com.linkspace.app.domain.share.SourceClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLogicTest {
    @Test fun classifiesSources() {
        assertEquals(ItemType.YOUTUBE, SourceClassifier.classify("www.youtube.com").type)
        assertEquals(ItemType.YOUTUBE, SourceClassifier.classify("youtu.be").type)
        assertEquals(ItemType.YOUTUBE, SourceClassifier.classify("m.youtube.com").type)
        assertEquals(ItemType.SOCIAL, SourceClassifier.classify("www.instagram.com").type)
        assertEquals("Instagram", SourceClassifier.classify("www.instagram.com").siteName)
        assertEquals(ItemType.SOCIAL, SourceClassifier.classify("mobile.twitter.com").type)
        assertEquals(ItemType.LINK, SourceClassifier.classify("example.com").type)
        // Suffix match must not catch look-alike domains.
        assertEquals(ItemType.LINK, SourceClassifier.classify("notyoutube.com").type)
        assertEquals(ItemType.LINK, SourceClassifier.classify("evilinstagram.com").type)
    }

    @Test fun displayDomainDropsWww() {
        assertEquals("example.com", SourceClassifier.displayDomain("WWW.Example.com"))
    }

    @Test fun textWithUrl_isLinkWithHint() {
        val parsed = ShareTextParser.parse("Great read https://example.com/post?utm_source=x")
        parsed as ShareTextParser.Parsed.Link
        assertEquals("https://example.com/post", parsed.normalized.url)
        assertEquals("Great read", parsed.hint)
    }

    @Test fun urlOnly_hasNoHint() {
        val parsed = ShareTextParser.parse("https://example.com/") as ShareTextParser.Parsed.Link
        assertNull(parsed.hint)
    }

    @Test fun plainText_isNote() {
        val parsed = ShareTextParser.parse("  buy milk and eggs  ")
        assertTrue(parsed is ShareTextParser.Parsed.Plain)
        assertEquals("buy milk and eggs", (parsed as ShareTextParser.Parsed.Plain).text)
    }

    @Test fun cleanTitle_takesFirstLineAndCaps() {
        assertEquals("Hello world", ShareTextParser.cleanTitle("\n  Hello   world \nsecond"))
        assertEquals(5, ShareTextParser.cleanTitle("abcdefghij", 5)?.length)
        assertNull(ShareTextParser.cleanTitle("   "))
        assertNull(ShareTextParser.cleanTitle(null))
    }
}
