package com.linkspace.app.domain.model

/** Where the user is with an item. Set by hand; kept on this device only. */
enum class ReadStatus {
    UNREAD,
    READING,
    DONE;

    companion object {
        fun fromName(name: String?): ReadStatus = entries.firstOrNull { it.name == name } ?: UNREAD
    }
}
