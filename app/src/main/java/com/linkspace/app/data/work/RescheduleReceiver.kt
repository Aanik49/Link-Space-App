package com.linkspace.app.data.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.linkspace.app.data.repository.ReminderRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Recomputes reminder delays after a reboot, an app update, or a clock or time-zone change. WorkManager delays are
 * relative, so without this a changed clock would move a reminder to the wrong moment.
 */
@AndroidEntryPoint
class RescheduleReceiver : BroadcastReceiver() {
    @Inject lateinit var reminders: ReminderRepository

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                reminders.rescheduleAll()
            } finally {
                pending.finish()
            }
        }
    }
}
