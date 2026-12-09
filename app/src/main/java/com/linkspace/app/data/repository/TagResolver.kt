package com.linkspace.app.data.repository

import com.linkspace.app.data.local.dao.TagDao
import com.linkspace.app.data.local.entity.TagEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Turns typed tag names into tag ids, creating tags that do not exist yet. Call inside a transaction. */
@Singleton
class TagResolver @Inject constructor(private val tagDao: TagDao) {
    suspend fun ensure(names: List<String>): List<String> =
        names.mapNotNull { SaveRepository.cleanTag(it) }
            .distinctBy { it.lowercase() }
            .take(SaveRepository.MAX_TAGS)
            .map { name ->
                tagDao.insert(TagEntity(name = name))
                checkNotNull(tagDao.getByNormalizedName(name.lowercase())) { "tag missing after insert" }.id
            }
}
