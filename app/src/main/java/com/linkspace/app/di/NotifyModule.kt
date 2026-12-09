package com.linkspace.app.di

import com.linkspace.app.data.notify.AndroidNotifier
import com.linkspace.app.data.notify.Notifier
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NotifyModule {
    @Binds @Singleton abstract fun notifier(impl: AndroidNotifier): Notifier
}
