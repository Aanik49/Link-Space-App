package com.linkspace.app.data.backup

import android.content.Context
import androidx.room.withTransaction
import coil3.SingletonImageLoader
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.BackupDao
import com.linkspace.app.data.work.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What LinkSpace keeps on this device, in four separate kinds:
 * records (the database), original files (what the user imported, in files/), thumbnails (downloaded previews,
 * safe to fetch again) and temporary files. Clearing thumbnails or temporary files never touches the first two.
 */
data class StorageUsage(
    val database: Long,
    val originalFiles: Long,
    val thumbnails: Long,
    val temporary: Long,
    val items: Int,
    val attachments: Int,
) {
    val total get() = database + originalFiles + thumbnails + temporary
}

@Singleton
class LocalDataRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: LinkSpaceDatabase,
    private val dao: BackupDao,
    private val scheduler: ReminderScheduler,
) {
    private val thumbnailDir get() = File(context.cacheDir, THUMBNAIL_DIR)

    suspend fun usage(): StorageUsage = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath(LinkSpaceDatabase.NAME)
        StorageUsage(
            database = listOf("", "-wal", "-shm", "-journal").sumOf { File(dbFile.path + it).takeIf(File::isFile)?.length() ?: 0L },
            originalFiles = listOf(FileImporter.ITEMS_DIR, FileImporter.COVERS_DIR).sumOf { size(File(context.filesDir, it)) },
            thumbnails = size(thumbnailDir),
            temporary = temporaryEntries().sumOf(::size),
            items = dao.liveItemCount(),
            attachments = dao.attachmentCount(),
        )
    }

    /** Deletes downloaded previews. Returns the bytes freed. The previews are downloaded again when needed. */
    suspend fun clearThumbnails(): Long = withContext(Dispatchers.IO) {
        val before = size(thumbnailDir)
        SingletonImageLoader.get(context).let { it.memoryCache?.clear(); it.diskCache?.clear() }
        thumbnailDir.deleteRecursively()
        (before - size(thumbnailDir)).coerceAtLeast(0)
    }

    /** Deletes the cache folder's other contents (web page cache and similar). Returns the bytes freed. */
    suspend fun clearTemporary(): Long = withContext(Dispatchers.IO) {
        val entries = temporaryEntries()
        val before = entries.sumOf(::size)
        entries.forEach { it.deleteRecursively() }
        (before - temporaryEntries().sumOf(::size)).coerceAtLeast(0)
    }

    /**
     * Removes every record and every imported file from this device. Settings stay. While signed in, the removal
     * also reaches the cloud copy at the next sync (the same as deleting each item by hand). The caller must say so.
     */
    suspend fun deleteLibrary() {
        val reminderIds = dao.allReminderIds()
        db.withTransaction {
            dao.deleteReminders()
            dao.deleteItemCollections()
            dao.deleteItemTags()
            dao.deleteItems()
            dao.deleteCollections()
            dao.deleteTags()
            dao.deleteSmartLists()
        }
        reminderIds.forEach(scheduler::cancel)
        withContext(Dispatchers.IO) {
            // Both folders belong to this app alone, so they are removed as a whole.
            listOf(FileImporter.ITEMS_DIR, FileImporter.COVERS_DIR).forEach { File(context.filesDir, it).deleteRecursively() }
        }
        clearThumbnails()
    }

    private fun temporaryEntries(): List<File> = context.cacheDir.listFiles().orEmpty().filter { it.name != THUMBNAIL_DIR }

    private fun size(file: File): Long = when {
        file.isFile -> file.length()
        file.isDirectory -> file.walkTopDown().filter(File::isFile).sumOf(File::length)
        else -> 0L
    }

    companion object {
        /** The image loader's disk cache lives here. See LinkSpaceApp. */
        const val THUMBNAIL_DIR = "thumbnails"
    }
}
