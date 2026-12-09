package com.linkspace.app.di

import com.linkspace.app.data.network.SafeHttp
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    /** The only HTTP client in the app. It blocks non-public addresses and non-HTTPS hops. */
    @Provides
    @Singleton
    fun provideHttpClient(): OkHttpClient = SafeHttp.newClient()
}
