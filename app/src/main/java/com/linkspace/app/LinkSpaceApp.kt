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
import javax.inject.Inject

@HiltAndroidApp
class LinkSpaceApp : Application(), SingletonImageLoader.Factory {
    @Inject lateinit var httpClient: OkHttpClient
    @Inject lateinit var metadataScheduler: MetadataScheduler
    @Inject lateinit var reminders: ReminderRepository

    override fun onCreate() {
        super.onCreate()
        // Picks up links whose details could not be fetched last time (offline, app closed).
        metadataScheduler.schedule(ExistingWorkPolicy.KEEP)
        // Keeps reminders and the daily or weekly notification on time after any change since the last run.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { reminders.rescheduleAll() }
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
            .build()
}
