package com.linkspace.app.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.DomainCount
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.search.SearchSql
import com.linkspace.app.data.local.search.SqlQuery
import com.linkspace.app.domain.library.SearchRequest
import com.linkspace.app.domain.model.LibraryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/** Offline search over the Room database. Nothing here leaves the device. */
@Singleton
class SearchRepository @Inject constructor(
    private val itemDao: SavedItemDao,
    private val library: LibraryRepository,
) {
    /** One window of results. The list grows by raising [SearchRequest.limit]; Room re-runs the query when data changes. */
    fun observe(request: SearchRequest, now: Long = nowMillis()): Flow<List<LibraryItem>> =
        library.linked(itemDao.search(SearchSql.list(request, now).toQuery()))

    fun observeCount(request: SearchRequest, now: Long = nowMillis()): Flow<Int> =
        itemDao.searchCount(SearchSql.count(request, now).toQuery()).distinctUntilChanged()

    fun observeDomains(): Flow<List<DomainCount>> = itemDao.observeDomains()

    private fun SqlQuery.toQuery() = SimpleSQLiteQuery(sql, args.toTypedArray())
}
