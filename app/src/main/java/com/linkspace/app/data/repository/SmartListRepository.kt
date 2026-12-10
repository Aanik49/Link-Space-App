package com.linkspace.app.data.repository

import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.SmartListDao
import com.linkspace.app.data.local.entity.SmartListEntity
import com.linkspace.app.domain.library.SearchFilters
import com.linkspace.app.domain.library.SmartList
import com.linkspace.app.domain.library.SmartListCodec
import com.linkspace.app.domain.library.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Saved searches. They live on this device only. */
@Singleton
class SmartListRepository @Inject constructor(private val dao: SmartListDao) {
    fun observe(): Flow<List<SmartList>> = dao.observeAll().map { rows -> rows.map { SmartListCodec.decode(it.id, it.name, it.criteria) } }

    suspend fun get(id: String): SmartList? = dao.get(id)?.let { SmartListCodec.decode(it.id, it.name, it.criteria) }

    /** Returns false when the name is blank. */
    suspend fun save(name: String, query: String, filters: SearchFilters, sort: SortOrder): Boolean {
        val clean = name.trim().take(MAX_NAME)
        if (clean.isEmpty()) return false
        dao.upsert(SmartListEntity(name = clean, criteria = SmartListCodec.encode(query.trim(), filters, sort), createdAt = nowMillis()))
        return true
    }

    suspend fun delete(id: String) = dao.delete(id)

    companion object { const val MAX_NAME = 40 }
}
