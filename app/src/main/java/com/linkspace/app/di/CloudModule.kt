package com.linkspace.app.di

import android.content.Context
import com.linkspace.app.data.sync.CloudAuth
import com.linkspace.app.data.sync.CloudConfig
import com.linkspace.app.data.sync.CloudFiles
import com.linkspace.app.data.sync.CloudStore
import com.linkspace.app.data.sync.UnavailableCloud
import com.linkspace.app.data.sync.firebase.FirebaseCloudAuth
import com.linkspace.app.data.sync.firebase.FirestoreCloudStore
import com.linkspace.app.data.sync.firebase.StorageCloudFiles
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Picks the real Firebase classes only when the build is configured. Otherwise Firebase classes are never touched. */
@Module
@InstallIn(SingletonComponent::class)
object CloudModule {
    @Provides @Singleton fun cloudAuth(@ApplicationContext context: Context): CloudAuth =
        if (CloudConfig.isConfigured(context)) FirebaseCloudAuth(context) else UnavailableCloud()

    @Provides @Singleton fun cloudStore(@ApplicationContext context: Context): CloudStore =
        if (CloudConfig.isConfigured(context)) FirestoreCloudStore() else UnavailableCloud()

    @Provides @Singleton fun cloudFiles(@ApplicationContext context: Context): CloudFiles =
        if (CloudConfig.isConfigured(context)) StorageCloudFiles() else UnavailableCloud()
}
