package com.linkspace.app.di

import android.content.Context
import androidx.room.Room
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.Migrations
import com.linkspace.app.data.local.SyncSchema
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.ReminderDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.dao.SyncDao
import com.linkspace.app.data.local.dao.TagDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): LinkSpaceDatabase =
        Room.databaseBuilder(context, LinkSpaceDatabase::class.java, LinkSpaceDatabase.NAME).addMigrations(Migrations.MIGRATION_1_2, Migrations.MIGRATION_2_3, Migrations.MIGRATION_3_4, Migrations.MIGRATION_4_5, Migrations.MIGRATION_5_6, Migrations.MIGRATION_6_7)
            .addCallback(SyncSchema.callback).build()

    @Provides fun provideSavedItemDao(db: LinkSpaceDatabase): SavedItemDao = db.savedItemDao()
    @Provides fun provideCollectionDao(db: LinkSpaceDatabase): CollectionDao = db.collectionDao()
    @Provides fun provideTagDao(db: LinkSpaceDatabase): TagDao = db.tagDao()
    @Provides fun provideReminderDao(db: LinkSpaceDatabase): ReminderDao = db.reminderDao()
    @Provides fun provideSyncDao(db: LinkSpaceDatabase): SyncDao = db.syncDao()
    @Provides fun provideSmartListDao(db: LinkSpaceDatabase): com.linkspace.app.data.local.dao.SmartListDao = db.smartListDao()
    @Provides fun provideBackupDao(db: LinkSpaceDatabase): com.linkspace.app.data.local.dao.BackupDao = db.backupDao()
}
