package com.linkspace.app

import android.app.Application
import androidx.work.ExistingWorkPolicy
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.linkspace.app.data.repository.ReminderRepository
import com.linkspace.app.data.work.MetadataScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import javax.inject.Inject

@HiltAndroidApp
class LinkSpaceApp : Application(), SingletonImageLoader.Factory {
    @Inject lateinit var httpClient: OkHttpClient
    @Inject lateinit var metadataScheduler: MetadataScheduler
    @Inject lateinit var reminders: ReminderRepository
    @Inject lateinit var itemRepository: com.linkspace.app.data.repository.ItemRepository
    @Inject lateinit var syncCoordinator: com.linkspace.app.data.sync.SyncCoordinator
    @Inject lateinit var preferences: com.linkspace.app.data.preferences.UserPreferencesRepository

    override fun onCreate() {
        super.onCreate()
        // Picks up links whose details could not be fetched last time (offline, app closed).
        metadataScheduler.schedule(ExistingWorkPolicy.KEEP)
        // Keeps reminders and the daily or weekly notification on time after any change since the last run.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch { reminders.rescheduleAll() }
        // Items that have been in the Trash for 30 days are deleted for good.
        scope.launch { runCatching { itemRepository.purgeExpired() } }
        setUpFirebase(scope)
    }

    /** Everything Firebase is skipped unless the build has a Firebase configuration. Guest mode never touches it. */
    private fun setUpFirebase(scope: CoroutineScope) {
        if (!com.linkspace.app.data.sync.CloudConfig.isConfigured(this)) return
        com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
            .installAppCheckProviderFactory(com.linkspace.app.data.sync.AppCheckProviders.factory())
        // Crash reports are off until the user turns them on in Profile.
        scope.launch {
            preferences.preferences.collect { com.google.firebase.crashlytics.FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(it.crashReports) }
        }
        syncCoordinator.start(scope)
    }

    /** Remote thumbnails use the same guarded client: HTTPS only, public addresses only. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = {
                            httpClient.newBuilder().followRedirects(true).followSslRedirects(true).build()
                        },
                    ),
                )
            }
            // A fixed folder, so Data Management can show its size and clear it without touching anything else.
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(java.io.File(context.cacheDir, com.linkspace.app.data.backup.LocalDataRepository.THUMBNAIL_DIR).toOkioPath())
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .build()
}
