package com.linkspace.app.domain.share

/** Decides whether shared text is a web link or a plain note. */
object ShareTextParser {
    sealed interface Parsed {
        /** @property hint text around the link (for example a tweet's words), usable as a title. */
        data class Link(val normalized: UrlNormalizer.Normalized, val hint: String?) : Parsed
        data class Plain(val text: String) : Parsed
    }

    fun parse(text: String): Parsed {
        val trimmed = text.trim()
        val found = UrlNormalizer.findUrl(trimmed)
        val normalized = found?.let { UrlNormalizer.normalize(it) }
        if (found == null || normalized == null) return Parsed.Plain(trimmed)
        val hint = trimmed.replace(found, " ").let(::cleanTitle)
        return Parsed.Link(normalized, hint)
    }

    /** First line, collapsed whitespace, capped. Null when nothing useful is left. */
    fun cleanTitle(raw: String?, maxLength: Int = 200): String? {
        val line = raw?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: return null
        val collapsed = line.replace(Regex("\\s+"), " ")
        return collapsed.take(maxLength).ifBlank { null }
    }
}
