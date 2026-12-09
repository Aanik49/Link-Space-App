package com.linkspace.app.domain.revisit

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Quiet hours as minutes of the day. A window such as 22:00 to 07:00 wraps past midnight. */
data class QuietHours(val enabled: Boolean, val startMinute: Int, val endMinute: Int) {
    fun contains(minuteOfDay: Int): Boolean = when {
        !enabled || startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }
}

enum class ReminderPreset(val days: Long) { TOMORROW(1), IN_3_DAYS(3), IN_7_DAYS(7) }

object ReminderTimes {
    /** The preset day at the user's preferred time of day. */
    fun preset(preset: ReminderPreset, now: Long, zone: ZoneId, minuteOfDay: Int): Long {
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(preset.days)
        return at(day, minuteOfDay, zone)
    }

    /** The next time [minuteOfDay] comes up, today if it is still ahead of [now], else tomorrow. */
    fun nextOccurrence(now: Long, zone: ZoneId, minuteOfDay: Int): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val candidate = at(today, minuteOfDay, zone)
        return if (candidate > now) candidate else at(today.plusDays(1), minuteOfDay, zone)
    }

    /** Moves a time that falls inside quiet hours to the end of the window. Other times are unchanged. */
    fun afterQuietHours(time: Long, quiet: QuietHours, zone: ZoneId): Long {
        val local = Instant.ofEpochMilli(time).atZone(zone)
        val minute = local.hour * 60 + local.minute
        if (!quiet.contains(minute)) return time
        val wrapsAndStillEvening = quiet.startMinute > quiet.endMinute && minute >= quiet.startMinute
        val day = if (wrapsAndStillEvening) local.toLocalDate().plusDays(1) else local.toLocalDate()
        return at(day, quiet.endMinute, zone)
    }

    private fun at(day: LocalDate, minuteOfDay: Int, zone: ZoneId): Long =
        LocalDateTime.of(day, LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)).atZone(zone).toInstant().toEpochMilli()
}

object RevisitDates {
    /** "MM-dd" of a moment in [zone]. A 29 February item only comes back in leap years. */
    fun monthDay(millis: Long, zone: ZoneId): String {
        val d = Instant.ofEpochMilli(millis).atZone(zone)
        return "%02d-%02d".format(d.monthValue, d.dayOfMonth)
    }

    fun startOfYear(millis: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun isSunday(millis: Long, zone: ZoneId): Boolean =
        Instant.ofEpochMilli(millis).atZone(zone).dayOfWeek == java.time.DayOfWeek.SUNDAY

    const val DAY_MILLIS = 86_400_000L
    const val WEEK_MILLIS = 7 * DAY_MILLIS

}

object DigestPlan {
    /** When the next daily or weekly notification should run, or null when neither is wanted. */
    fun nextRun(
        notificationsEnabled: Boolean,
        daily: Boolean,
        weekly: Boolean,
        minuteOfDay: Int,
        quiet: QuietHours,
        now: Long,
        zone: ZoneId,
    ): Long? {
        if (!notificationsEnabled || !(daily || weekly)) return null
        val preferred = ReminderTimes.nextOccurrence(now, zone, minuteOfDay)
        return ReminderTimes.afterQuietHours(preferred, quiet, zone)
    }
}
