package com.linkspace.app.data.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.linkspace.app.MainActivity
import com.linkspace.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidNotifier @Inject constructor(@ApplicationContext private val context: Context) : Notifier {
    private val manager = NotificationManagerCompat.from(context)

    init {
        ensureChannels()
    }

    override fun canPost(): Boolean = manager.areNotificationsEnabled() && hasPermission()

    override fun postReminder(reminderId: String, itemId: String, itemTitle: String) {
        post(
            id = reminderId.hashCode(),
            channel = CHANNEL_REMINDERS,
            title = context.getString(R.string.notification_reminder_title),
            text = itemTitle,
            itemId = itemId,
            priority = NotificationCompat.PRIORITY_DEFAULT,
        )
    }

    override fun postDailyNudge(forgotten: Int, onThisDay: Int, dueReminders: Int) {
        val parts = buildList {
            if (dueReminders > 0) add(context.resources.getQuantityString(R.plurals.notification_part_due, dueReminders, dueReminders))
            if (onThisDay > 0) add(context.resources.getQuantityString(R.plurals.notification_part_on_this_day, onThisDay, onThisDay))
            if (forgotten > 0) add(context.resources.getQuantityString(R.plurals.notification_part_forgotten, forgotten, forgotten))
        }
        post(DAILY_ID, CHANNEL_DIGEST, context.getString(R.string.notification_daily_title), parts.joinToString(", "), null, NotificationCompat.PRIORITY_LOW)
    }

    override fun postWeeklyRecap(saved: Int, opened: Int) {
        post(
            WEEKLY_ID, CHANNEL_DIGEST,
            context.getString(R.string.notification_weekly_title),
            context.getString(R.string.notification_weekly_text, saved, opened),
            null, NotificationCompat.PRIORITY_LOW,
        )
    }

    private fun post(id: Int, channel: String, title: String, text: String, itemId: String?, priority: Int) {
        if (!canPost()) return
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .also { if (itemId != null) it.putExtra(EXTRA_ITEM_ID, itemId) }
        val pending = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(priority)
            .setCategory(if (channel == CHANNEL_REMINDERS) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        // canPost() just confirmed the permission; lint cannot see through that check.
        @Suppress("MissingPermission")
        manager.notify(id, notification)
    }

    private fun hasPermission() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_reminders_description) },
        )
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_DIGEST, context.getString(R.string.channel_digest), NotificationManager.IMPORTANCE_LOW)
                .apply { description = context.getString(R.string.channel_digest_description) },
        )
    }

    companion object {
        const val CHANNEL_REMINDERS = "reminders"
        const val CHANNEL_DIGEST = "digest"
        const val EXTRA_ITEM_ID = "item_id"
        private const val DAILY_ID = 1001
        private const val WEEKLY_ID = 1002
    }
}
