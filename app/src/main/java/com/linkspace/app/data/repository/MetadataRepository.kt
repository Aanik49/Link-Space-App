package com.linkspace.app.data.repository

import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.network.FetchResult
import com.linkspace.app.data.network.MetadataFetcher
import com.linkspace.app.domain.model.MetadataStatus
import javax.inject.Inject
import javax.inject.Singleton

/** Fills in page details for links that were saved before details were known (for example offline). */
@Singleton
class MetadataRepository @Inject constructor(
    private val itemDao: SavedItemDao,
    private val fetcher: MetadataFetcher,
) {
    /** @return true when some links still need another try later. */
    suspend fun refreshPending(): Boolean {
        var retryLater = false
        for (item in itemDao.getPendingMetadata(MAX_ATTEMPTS)) {
            val url = item.url
            if (url == null) {
                itemDao.recordMetadataAttempt(item.id, MetadataStatus.NONE, nowMillis())
                continue
            }
            when (val result = fetcher.fetch(url)) {
                is FetchResult.Success -> itemDao.applyMetadata(
                    id = item.id,
                    title = result.metadata.title,
                    description = result.metadata.description,
                    siteName = result.metadata.siteName,
                    thumbnailUri = result.metadata.imageUrl,
                    article = result.metadata.isArticle,
                    status = MetadataStatus.DONE,
                    now = nowMillis(),
                )
                is FetchResult.Permanent ->
                    itemDao.recordMetadataAttempt(item.id, MetadataStatus.FAILED, nowMillis())
                is FetchResult.Transient -> {
                    val exhausted = item.metadataAttempts + 1 >= MAX_ATTEMPTS
                    val status = if (exhausted) MetadataStatus.FAILED else MetadataStatus.PENDING
                    itemDao.recordMetadataAttempt(item.id, status, nowMillis())
                    if (!exhausted) retryLater = true
                }
            }
        }
        return retryLater
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}
