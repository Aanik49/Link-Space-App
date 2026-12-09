package com.linkspace.app.data.repository

import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.ReminderDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.notify.Notifier
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.domain.model.UserPreferences
import com.linkspace.app.domain.revisit.QuietHours
import com.linkspace.app.domain.revisit.ReminderTimes
import com.linkspace.app.domain.revisit.RevisitDates
import kotlinx.coroutines.flow.first
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ReminderOutcome {
    data object Posted : ReminderOutcome
    /** Quiet hours: run again at [until]. */
    data class Deferred(val until: Long) : ReminderOutcome
    /** Done, cancelled, already shown, or notifications are off. A reminder skipped for the last reason stays open. */
    data object Skipped : ReminderOutcome
}

internal fun UserPreferences.quietHours() = QuietHours(quietHoursEnabled, quietStartMinute, quietEndMinute)

/** What happens when a reminder's time comes. Kept apart from the Worker so it can be tested without WorkManager. */
@Singleton
class ReminderProcessor @Inject constructor(
    private val reminders: ReminderDao,
    private val items: SavedItemDao,
    private val preferences: UserPreferencesRepository,
    private val notifier: Notifier,
    private val scheduler: ReminderScheduler,
) {
    suspend fun process(id: String, now: Long = nowMillis(), zone: ZoneId = ZoneId.systemDefault()): ReminderOutcome {
        val reminder = reminders.getById(id) ?: return ReminderOutcome.Skipped
        if (reminder.isDone || reminder.notifiedAt != null) return ReminderOutcome.Skipped
        val prefs = preferences.preferences.first()
        if (!prefs.notificationsEnabled || !notifier.canPost()) return ReminderOutcome.Skipped

        val allowedAt = ReminderTimes.afterQuietHours(now, prefs.quietHours(), zone)
        if (allowedAt > now) {
            scheduler.schedule(id, allowedAt, now)
            return ReminderOutcome.Deferred(allowedAt)
        }
        val item = items.getById(reminder.itemId) ?: return ReminderOutcome.Skipped
        notifier.postReminder(reminder.id, item.id, item.title)
        reminders.markNotified(reminder.id, now)
        return ReminderOutcome.Posted
    }
}

/** The optional daily nudge and weekly recap. Real counts only; nothing is posted when there is nothing to say. */
@Singleton
class DigestProcessor @Inject constructor(
    private val items: SavedItemDao,
    private val reminders: ReminderDao,
    private val preferences: UserPreferencesRepository,
    private val notifier: Notifier,
    private val repository: ReminderRepository,
) {
    suspend fun process(now: Long = nowMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        val prefs = preferences.preferences.first()
        if (prefs.notificationsEnabled && notifier.canPost()) {
            if (prefs.dailyNudge) nudge(prefs, now, zone)
            if (prefs.weeklyRecap && RevisitDates.isSunday(now, zone)) recap(now)
        }
        repository.rescheduleDigest(now, zone)
    }

    private suspend fun nudge(prefs: UserPreferences, now: Long, zone: ZoneId) {
        val cutoff = now - prefs.forgottenDays * RevisitDates.DAY_MILLIS
        val forgotten = items.observeForgottenCount(cutoff).first()
        val onThisDay = items.observeOnThisDay(RevisitDates.monthDay(now, zone), RevisitDates.startOfYear(now, zone), 50).first().size
        val due = reminders.countDue(now)
        if (forgotten + onThisDay + due > 0) notifier.postDailyNudge(forgotten, onThisDay, due)
    }

    private suspend fun recap(now: Long) {
        val since = now - RevisitDates.WEEK_MILLIS
        val saved = items.observeSavedSince(since).first()
        val opened = items.observeOpenedSince(since).first()
        if (saved + opened > 0) notifier.postWeeklyRecap(saved, opened)
    }
}
