package com.linkspace.app.domain.share

import com.linkspace.app.domain.model.ItemType

object SourceClassifier {
    data class Source(val type: ItemType, val siteName: String?)

    private val youtube = listOf("youtube.com", "youtu.be", "youtube-nocookie.com")

    private val social = mapOf(
        "instagram.com" to "Instagram",
        "facebook.com" to "Facebook",
        "fb.com" to "Facebook",
        "fb.watch" to "Facebook",
        "twitter.com" to "X",
        "x.com" to "X",
        "tiktok.com" to "TikTok",
        "reddit.com" to "Reddit",
        "redd.it" to "Reddit",
        "linkedin.com" to "LinkedIn",
        "threads.net" to "Threads",
        "threads.com" to "Threads",
        "pinterest.com" to "Pinterest",
        "pin.it" to "Pinterest",
        "snapchat.com" to "Snapchat",
        "tumblr.com" to "Tumblr",
        "bsky.app" to "Bluesky",
        "t.me" to "Telegram",
    )

    fun isYoutubeHost(host: String): Boolean = youtube.any { matches(host, it) }

    fun classify(host: String): Source {
        val h = host.lowercase()
        if (isYoutubeHost(h)) return Source(ItemType.YOUTUBE, "YouTube")
        social.entries.firstOrNull { matches(h, it.key) }?.let { return Source(ItemType.SOCIAL, it.value) }
        return Source(ItemType.LINK, null)
    }

    /** Host shown to the user: lower-case, no "www.". */
    fun displayDomain(host: String): String = host.lowercase().removePrefix("www.")

    private fun matches(host: String, domain: String) = host == domain || host.endsWith(".$domain")
}
