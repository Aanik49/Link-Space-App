package com.linkspace.app.data.repository

import androidx.room.withTransaction
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.ReminderDao
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.toDomain
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.domain.model.ReminderEntry
import com.linkspace.app.domain.revisit.DigestPlan
import com.linkspace.app.domain.revisit.QuietHours
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderRepository @Inject constructor(
    private val db: LinkSpaceDatabase,
    private val dao: ReminderDao,
    private val scheduler: ReminderScheduler,
    private val preferences: UserPreferencesRepository,
) {
    fun observePending(): Flow<List<ReminderEntry>> =
        dao.observePending().map { list -> list.map { ReminderEntry(it.reminder.id, it.reminder.remindAt, it.item.toDomain()) } }

    /** One open reminder per item: setting a new time replaces the old one. Returns false for a time in the past. */
    suspend fun set(itemId: String, remindAt: Long, now: Long = nowMillis()): Boolean {
        if (remindAt <= now) return false
        val reminder = ReminderEntity(itemId = itemId, remindAt = remindAt)
        val old = db.withTransaction {
            val ids = dao.idsForItem(itemId)
            dao.deleteForItem(itemId)
            dao.upsert(reminder)
            ids
        }
        old.forEach(scheduler::cancel)
        scheduler.schedule(reminder.id, remindAt, now)
        return true
    }

    suspend fun cancel(reminderId: String) {
        dao.delete(reminderId)
        scheduler.cancel(reminderId)
    }

    suspend fun markDone(reminderId: String) {
        dao.markDone(reminderId)
        scheduler.cancel(reminderId)
    }

    /** Recomputes every pending delay and the next digest. Safe to call any number of times. */
    suspend fun rescheduleAll(now: Long = nowMillis()) {
        dao.getSchedulable().forEach { scheduler.schedule(it.id, it.remindAt, now) }
        rescheduleDigest(now)
    }

    suspend fun rescheduleDigest(now: Long = nowMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        val p = preferences.preferences.first()
        val next = DigestPlan.nextRun(
            notificationsEnabled = p.notificationsEnabled,
            daily = p.dailyNudge,
            weekly = p.weeklyRecap,
            minuteOfDay = p.reminderMinute,
            quiet = QuietHours(p.quietHoursEnabled, p.quietStartMinute, p.quietEndMinute),
            now = now,
            zone = zone,
        )
        if (next == null) scheduler.cancelDigest() else scheduler.scheduleDigest(next, now)
    }
}
