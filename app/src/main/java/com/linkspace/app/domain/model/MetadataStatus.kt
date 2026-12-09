package com.linkspace.app.domain.model

/** Where an item stands with background page-detail fetching. */
enum class MetadataStatus {
    /** Not a web link, or nothing to fetch. */
    NONE,
    /** Waiting for internet or for a retry. */
    PENDING,
    DONE,
    /** Gave up: blocked address, not a web page, or too many attempts. */
    FAILED;

    companion object {
        fun fromName(name: String): MetadataStatus = entries.firstOrNull { it.name == name } ?: NONE
    }
}
