package com.linkspace.app.network

import com.linkspace.app.data.network.HtmlMetadataParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlMetadataParserTest {
    private val base = "https://example.com/a/b".toHttpUrl()

    @Test fun readsOpenGraph() {
        val html = """
            <html><head><title>Plain title</title>
            <meta property="og:title" content="OG &amp; Title">
            <meta property="og:description" content='A "quoted" description'>
            <meta property="og:image" content="/img/cover.png">
            <meta property="og:site_name" content="Example">
            </head><body>x</body></html>
        """.trimIndent()
        val m = HtmlMetadataParser.parse(html, base)
        assertEquals("OG & Title", m.title)
        assertEquals("A \"quoted\" description", m.description)
        assertEquals("https://example.com/img/cover.png", m.imageUrl)
        assertEquals("Example", m.siteName)
    }

    @Test fun fallsBackToHtmlTitleAndMetaDescription() {
        val html = "<head><title>\n  Just   a title </title><meta name=\"description\" content=\"desc\"></head>"
        val m = HtmlMetadataParser.parse(html, base)
        assertEquals("Just a title", m.title)
        assertEquals("desc", m.description)
        assertNull(m.imageUrl)
    }

    @Test fun ignoresMetaInsideScriptsAndComments() {
        val html = """
            <head><!-- <meta property="og:title" content="commented"> -->
            <script>var s = '<meta property="og:title" content="from script">';</script>
            <meta property="og:title" content="real"></head>
        """.trimIndent()
        assertEquals("real", HtmlMetadataParser.parse(html, base).title)
    }

    @Test fun dropsNonHttpsImages() {
        val html = """<meta property="og:image" content="http://example.com/a.png">"""
        assertNull(HtmlMetadataParser.parse(html, base).imageUrl)
        val js = """<meta property="og:image" content="javascript:alert(1)">"""
        assertNull(HtmlMetadataParser.parse(js, base).imageUrl)
    }

    @Test fun decodesNumericEntities() {
        val html = """<meta property="og:title" content="Caf&#233; &#x1F600;">"""
        assertEquals("Café 😀", HtmlMetadataParser.parse(html, base).title)
    }

    @Test fun emptyPageGivesEmptyMetadata() {
        assertTrue(HtmlMetadataParser.parse("<html></html>", base).isEmpty)
    }

    @Test fun capsLongTitle() {
        val html = "<title>" + "a".repeat(1000) + "</title>"
        assertEquals(200, HtmlMetadataParser.parse(html, base).title?.length)
    }

    @Test fun ogTypeArticle_isArticle() {
        assertTrue(HtmlMetadataParser.parse("""<meta property="og:type" content="article">""", base).isArticle)
        assertEquals(false, HtmlMetadataParser.parse("""<meta property="og:type" content="website">""", base).isArticle)
    }
}
