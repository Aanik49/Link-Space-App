package com.linkspace.app.data.sync

import android.content.Context
import com.google.firebase.FirebaseApp

/** True only when the build has a Firebase configuration (google-services.json was present at build time). */
object CloudConfig {
    /**
     * PDF and image files go to Firebase Storage, which needs the paid Blaze plan. Off keeps the app on the free plan:
     * item details sync, the files stay on the device. Turn on only after enabling Storage and publishing storage.rules.
     */
    @Volatile var fileSync = false

    /** Links, articles, videos, social posts and notes sync. Images, PDFs and files stay on the device unless [fileSync] is on. */
    fun syncs(type: com.linkspace.app.domain.model.ItemType): Boolean = fileSync || type !in FILE_TYPES
    private val FILE_TYPES = setOf(com.linkspace.app.domain.model.ItemType.IMAGE, com.linkspace.app.domain.model.ItemType.PDF, com.linkspace.app.domain.model.ItemType.FILE)

    fun isConfigured(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
}
