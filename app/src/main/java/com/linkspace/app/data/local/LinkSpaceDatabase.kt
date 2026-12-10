package com.linkspace.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.linkspace.app.data.local.dao.BackupDao
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.ReminderDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.dao.SmartListDao
import com.linkspace.app.data.local.dao.SyncDao
import com.linkspace.app.data.local.dao.TagDao
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.SmartListEntity
import com.linkspace.app.data.local.entity.SyncMetaEntity
import com.linkspace.app.data.local.entity.SyncOperationEntity
import com.linkspace.app.data.local.entity.TagEntity

@Database(
    entities = [
        SavedItemEntity::class,
        CollectionEntity::class,
        ItemCollectionCrossRef::class,
        TagEntity::class,
        ItemTagCrossRef::class,
        ReminderEntity::class,
        SyncOperationEntity::class,
        SyncMetaEntity::class,
        SmartListEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LinkSpaceDatabase : RoomDatabase() {
    abstract fun savedItemDao(): SavedItemDao
    abstract fun collectionDao(): CollectionDao
    abstract fun tagDao(): TagDao
    abstract fun reminderDao(): ReminderDao
    abstract fun syncDao(): SyncDao
    abstract fun backupDao(): BackupDao
    abstract fun smartListDao(): SmartListDao

    companion object {
        const val NAME = "linkspace.db"
    }
}
