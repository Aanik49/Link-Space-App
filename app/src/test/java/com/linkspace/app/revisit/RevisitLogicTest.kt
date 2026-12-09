package com.linkspace.app.revisit

import com.linkspace.app.domain.revisit.DigestPlan
import com.linkspace.app.domain.revisit.QuietHours
import com.linkspace.app.domain.revisit.ReminderPreset
import com.linkspace.app.domain.revisit.ReminderTimes
import com.linkspace.app.domain.revisit.RevisitDates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RevisitLogicTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private fun ms(y: Int, mo: Int, d: Int, h: Int = 0, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private val night = QuietHours(true, 22 * 60, 7 * 60)

    @Test fun quietHours_wrapPastMidnight() {
        assertTrue(night.contains(23 * 60))
        assertTrue(night.contains(3 * 60))
        assertFalse(night.contains(7 * 60))
        assertFalse(night.contains(12 * 60))
    }

    @Test fun quietHours_disabledOrEmptyNeverMatch() {
        assertFalse(QuietHours(false, 22 * 60, 7 * 60).contains(23 * 60))
        assertFalse(QuietHours(true, 600, 600).contains(600))
    }

    @Test fun quietHours_sameDayWindow() {
        val q = QuietHours(true, 13 * 60, 15 * 60)
        assertTrue(q.contains(14 * 60))
        assertFalse(q.contains(15 * 60))
    }

    @Test fun preset_landsOnPreferredTimeNDaysAhead() {
        val now = ms(2026, 12, 9, 15, 30)
        assertEquals(ms(2026, 12, 10, 9, 0), ReminderTimes.preset(ReminderPreset.TOMORROW, now, zone, 540))
        assertEquals(ms(2026, 12, 12, 9, 0), ReminderTimes.preset(ReminderPreset.IN_3_DAYS, now, zone, 540))
        assertEquals(ms(2026, 12, 16, 9, 0), ReminderTimes.preset(ReminderPreset.IN_7_DAYS, now, zone, 540))
    }

    @Test fun preset_crossesMonthAndYear() {
        assertEquals(ms(2027, 1, 3, 8, 0), ReminderTimes.preset(ReminderPreset.IN_7_DAYS, ms(2026, 12, 27, 23, 59), zone, 480))
    }

    @Test fun nextOccurrence_todayIfAheadElseTomorrow() {
        assertEquals(ms(2026, 12, 9, 18, 0), ReminderTimes.nextOccurrence(ms(2026, 12, 9, 10, 0), zone, 18 * 60))
        assertEquals(ms(2026, 12, 10, 9, 0), ReminderTimes.nextOccurrence(ms(2026, 12, 9, 10, 0), zone, 9 * 60))
    }

    @Test fun afterQuietHours_movesEveningAndEarlyMorning() {
        assertEquals(ms(2026, 12, 10, 7, 0), ReminderTimes.afterQuietHours(ms(2026, 12, 9, 23, 0), night, zone))
        assertEquals(ms(2026, 12, 9, 7, 0), ReminderTimes.afterQuietHours(ms(2026, 12, 9, 3, 0), night, zone))
        val noon = ms(2026, 12, 9, 12, 0)
        assertEquals(noon, ReminderTimes.afterQuietHours(noon, night, zone))
    }

    @Test fun monthDay_matchesSameDateAcrossYears() {
        assertEquals(RevisitDates.monthDay(ms(2024, 12, 9, 1), zone), RevisitDates.monthDay(ms(2026, 12, 9, 23), zone))
        assertEquals("02-29", RevisitDates.monthDay(ms(2024, 2, 29), zone))
    }

    @Test fun monthDay_usesDeviceZoneNotUtc() {
        // 00:30 Dhaka on 9 Dec is still 8 Dec in UTC.
        assertEquals("12-09", RevisitDates.monthDay(ms(2026, 12, 9, 0, 30), zone))
    }

    @Test fun isSunday() {
        assertTrue(RevisitDates.isSunday(ms(2026, 12, 13, 10), zone))
        assertFalse(RevisitDates.isSunday(ms(2026, 12, 9, 10), zone))
    }

    @Test fun digest_nullWhenOffOrNothingWanted() {
        val now = ms(2026, 12, 9, 10)
        assertNull(DigestPlan.nextRun(false, true, true, 540, night, now, zone))
        assertNull(DigestPlan.nextRun(true, false, false, 540, night, now, zone))
    }

    @Test fun digest_respectsQuietHours() {
        val now = ms(2026, 12, 9, 10)
        // 23:00 preferred falls inside quiet hours, so it waits for 07:00 next day.
        assertEquals(ms(2026, 12, 10, 7, 0), DigestPlan.nextRun(true, true, false, 23 * 60, night, now, zone))
        assertEquals(ms(2026, 12, 10, 9, 0), DigestPlan.nextRun(true, true, false, 9 * 60, night, now, zone))
    }
}
