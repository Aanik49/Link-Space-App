package com.linkspace.app.data.repository

import androidx.room.withTransaction
import android.net.Uri
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.entity.CollectionEntity
import javax.inject.Inject
import javax.inject.Singleton

data class CollectionDraft(
    val name: String,
    val description: String? = null,
    val iconName: String? = null,
    val colorHex: String? = null,
    val coverPath: String? = null,
)

sealed interface CollectionResult {
    data class Saved(val id: String) : CollectionResult
    data object NameTaken : CollectionResult
    data object InvalidName : CollectionResult
}

@Singleton
class CollectionRepository @Inject constructor(
    private val db: LinkSpaceDatabase,
    private val collectionDao: CollectionDao,
    private val fileImporter: FileImporter,
) {
    suspend fun create(draft: CollectionDraft): CollectionResult = db.withTransaction {
        val name = SaveRepository.cleanName(draft.name, SaveRepository.MAX_NAME) ?: return@withTransaction CollectionResult.InvalidName
        if (collectionDao.findByName(name) != null) return@withTransaction CollectionResult.NameTaken
        val entity = CollectionEntity(
            name = name,
            description = clean(draft.description),
            iconName = draft.iconName,
            colorHex = draft.colorHex,
            coverPath = draft.coverPath,
        )
        collectionDao.upsert(entity)
        CollectionResult.Saved(entity.id)
    }

    suspend fun update(id: String, draft: CollectionDraft): CollectionResult {
        var oldCover: String? = null
        val result = db.withTransaction {
            val existing = collectionDao.getById(id) ?: return@withTransaction CollectionResult.InvalidName
            val name = SaveRepository.cleanName(draft.name, SaveRepository.MAX_NAME) ?: return@withTransaction CollectionResult.InvalidName
            val clash = collectionDao.findByName(name)
            if (clash != null && clash.id != id) return@withTransaction CollectionResult.NameTaken
            if (existing.coverPath != draft.coverPath) oldCover = existing.coverPath
            collectionDao.upsert(
                existing.copy(
                    name = name,
                    description = clean(draft.description),
                    iconName = draft.iconName,
                    colorHex = draft.colorHex,
                    coverPath = draft.coverPath,
                    updatedAt = nowMillis(),
                ),
            )
            CollectionResult.Saved(id)
        }
        // Files go only after the database change is safe.
        if (result is CollectionResult.Saved) fileImporter.deleteFolderOf(oldCover)
        return result
    }

    /** Deletes the collection and its membership links. The saved items are not touched. */
    suspend fun delete(id: String) {
        var cover: String? = null
        db.withTransaction {
            cover = collectionDao.getById(id)?.coverPath
            collectionDao.delete(id)
        }
        fileImporter.deleteFolderOf(cover)
    }

    suspend fun importCover(uri: Uri): String? = fileImporter.importCover(uri)

    suspend fun discardCover(path: String?) = fileImporter.deleteFolderOf(path)

    private fun clean(text: String?) = text?.trim()?.take(MAX_DESCRIPTION)?.ifEmpty { null }

    private companion object {
        const val MAX_DESCRIPTION = 200
    }
}
