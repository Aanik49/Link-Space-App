package com.linkspace.app.data.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.linkspace.app.core.util.nowMillis
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderWorkerEntryPoint {
    fun reminderProcessor(): com.linkspace.app.data.repository.ReminderProcessor
    fun digestProcessor(): com.linkspace.app.data.repository.DigestProcessor
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        EntryPointAccessors.fromApplication(applicationContext, ReminderWorkerEntryPoint::class.java)
            .reminderProcessor().process(id)
        return Result.success()
    }

    companion object {
        const val KEY_ID = "reminder_id"
    }
}

class DigestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, ReminderWorkerEntryPoint::class.java)
            .digestProcessor().process()
        return Result.success()
    }
}

/**
 * Schedules reminders with WorkManager. Android may delay the work by a few minutes in Doze or under battery limits;
 * that is the trade for not needing the exact-alarm permission. WorkManager keeps its queue across reboots, and
 * [rescheduleAll] (app start, boot, time or zone change) recomputes every delay so none is lost or shifted.
 */
@Singleton
class ReminderScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val work get() = WorkManager.getInstance(context)

    fun schedule(reminderId: String, atMillis: Long, now: Long = nowMillis()) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay((atMillis - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putString(ReminderWorker.KEY_ID, reminderId).build())
            .addTag(TAG_REMINDER)
            .build()
        work.enqueueUniqueWork(reminderWorkName(reminderId), ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(reminderId: String) {
        work.cancelUniqueWork(reminderWorkName(reminderId))
    }

    fun scheduleDigest(atMillis: Long, now: Long = nowMillis()) {
        val request = OneTimeWorkRequestBuilder<DigestWorker>()
            .setInitialDelay((atMillis - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        work.enqueueUniqueWork(DIGEST_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelDigest() {
        work.cancelUniqueWork(DIGEST_WORK)
    }

    companion object {
        const val TAG_REMINDER = "reminder"
        const val DIGEST_WORK = "digest"
        fun reminderWorkName(id: String) = "reminder-$id"
    }
}
