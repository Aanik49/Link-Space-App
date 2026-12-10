package com.linkspace.app.domain

import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.domain.model.TrashPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashPolicyTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun `an item is kept thirty days`() {
        assertEquals(30, TrashPolicy.daysLeft(deletedAt = 1_000, now = 1_000))
        assertEquals(29, TrashPolicy.daysLeft(deletedAt = 1_000, now = 1_000 + day + 1))
        assertEquals(30, TrashPolicy.daysLeft(deletedAt = 1_000, now = 1_001))
        assertEquals(1, TrashPolicy.daysLeft(deletedAt = 0, now = 29 * day + 1))
    }

    @Test fun `days left never go below zero`() {
        assertEquals(0, TrashPolicy.daysLeft(deletedAt = 0, now = 30 * day))
        assertEquals(0, TrashPolicy.daysLeft(deletedAt = 0, now = 90 * day))
    }

    @Test fun `cutoff matches the retention`() {
        val now = 100 * day
        assertEquals(70 * day, TrashPolicy.cutoff(now))
        assertTrue(TrashPolicy.purgeAt(70 * day) <= now)
        assertTrue(TrashPolicy.purgeAt(71 * day) > now)
    }

    @Test fun `unknown reading status names mean unread`() {
        assertEquals(ReadStatus.UNREAD, ReadStatus.fromName(null))
        assertEquals(ReadStatus.UNREAD, ReadStatus.fromName("nonsense"))
        assertEquals(ReadStatus.DONE, ReadStatus.fromName("DONE"))
    }
}
