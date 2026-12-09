package com.linkspace.app.data.notify

/** Posts LinkSpace notifications. An interface so the logic that decides when to notify can be tested without a device. */
interface Notifier {
    /** False when the user turned notifications off for the app (or never allowed them on Android 13 and later). */
    fun canPost(): Boolean

    fun postReminder(reminderId: String, itemId: String, itemTitle: String)

    fun postDailyNudge(forgotten: Int, onThisDay: Int, dueReminders: Int)

    fun postWeeklyRecap(saved: Int, opened: Int)
}
