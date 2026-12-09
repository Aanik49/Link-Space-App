package com.linkspace.app.data.network

import okhttp3.HttpUrl

data class PageMetadata(
    val title: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    val siteName: String? = null,
    /** Page declares og:type=article. */
    val isArticle: Boolean = false,
) {
    val isEmpty get() = title == null && description == null && imageUrl == null && siteName == null
}

/**
 * Reads Open Graph, Twitter card and plain HTML tags from page text.
 * It only scans text. No script runs and nothing is rendered.
 */
object HtmlMetadataParser {
    private val comments = Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL))
    private val scripts = Regex("<(script|style|noscript)\\b.*?</\\1\\s*>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val metaTag = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val attribute = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")
    private val titleTag = Regex("<title[^>]*>(.*?)</title\\s*>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val numericEntity = Regex("&#(x[0-9a-fA-F]+|\\d+);")

    fun parse(html: String, baseUrl: HttpUrl): PageMetadata {
        val clean = html.replace(comments, "").replace(scripts, "")
        val meta = mutableMapOf<String, String>()
        for (tag in metaTag.findAll(clean)) {
            val attrs = attribute.findAll(tag.value).associate { m ->
                m.groupValues[1].lowercase() to (m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: "")
            }
            val key = (attrs["property"] ?: attrs["name"])?.lowercase() ?: continue
            val content = attrs["content"] ?: continue
            meta.putIfAbsent(key, content)
        }
        val htmlTitle = titleTag.find(clean)?.groupValues?.get(1)

        fun first(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { meta[it]?.let(::tidy)?.takeIf { v -> v.isNotEmpty() } }

        return PageMetadata(
            title = first("og:title", "twitter:title")?.take(MAX_TITLE) ?: htmlTitle?.let(::tidy)?.takeIf { it.isNotEmpty() }?.take(MAX_TITLE),
            description = first("og:description", "twitter:description", "description")?.take(MAX_DESCRIPTION),
            imageUrl = first("og:image:secure_url", "og:image", "twitter:image")?.let { resolveImage(it, baseUrl) },
            siteName = first("og:site_name")?.take(MAX_TITLE),
            isArticle = meta["og:type"]?.trim()?.lowercase() == "article",
        )
    }

    /** Only https images are kept. Relative paths resolve against the page address. */
    private fun resolveImage(value: String, baseUrl: HttpUrl): String? {
        val resolved = baseUrl.resolve(value) ?: return null
        return resolved.toString().takeIf { resolved.isHttps && it.length <= MAX_URL }
    }

    internal fun tidy(raw: String): String = decodeEntities(raw).replace(Regex("\\s+"), " ").trim()

    internal fun decodeEntities(text: String): String {
        val named = text
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&apos;", "'").replace("&nbsp;", " ").replace("&amp;", "&")
        return numericEntity.replace(named) { m ->
            val v = m.groupValues[1]
            val code = if (v.startsWith("x", true)) v.drop(1).toIntOrNull(16) else v.toIntOrNull()
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
    }

    private const val MAX_TITLE = 200
    private const val MAX_DESCRIPTION = 500
    private const val MAX_URL = 2048
}
