package com.linkspace.app.domain.model

enum class ItemType {
    LINK, ARTICLE, YOUTUBE, SOCIAL, IMAGE, PDF, FILE, NOTE;

    companion object {
        /** Unknown stored values fall back to LINK so an old or newer row never crashes a read. */
        fun fromName(name: String): ItemType = entries.firstOrNull { it.name == name } ?: LINK
    }
}
