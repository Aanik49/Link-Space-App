package com.linkspace.app.domain.model

/** How long a trashed item is kept before it is deleted for good. */
object TrashPolicy {
    const val KEEP_DAYS = 30
    private const val DAY = 24L * 60 * 60 * 1000

    fun purgeAt(deletedAt: Long) = deletedAt + KEEP_DAYS * DAY

    /** Days left, counting a started day as a day, never below 0. A trashed item with 0 days left goes at the next cleanup. */
    fun daysLeft(deletedAt: Long, now: Long): Int = ((purgeAt(deletedAt) - now).coerceAtLeast(0) + DAY - 1).div(DAY).toInt()

    /** Items trashed at or before this moment are due. */
    fun cutoff(now: Long) = now - KEEP_DAYS * DAY
}
