package com.linkspace.app.data.local

import com.linkspace.app.data.local.dao.CollectionWithCount
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.SavedItem

fun SavedItemEntity.toDomain() = SavedItem(
    id = id,
    type = type,
    title = title,
    url = url,
    domain = domain,
    siteName = siteName,
    description = description,
    note = content,
    thumbnailUri = thumbnailUri,
    localPath = localUri,
    mimeType = mimeType,
    isFavorite = isFavorite,
    isArchived = isArchived,
    metadataStatus = metadataStatus,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastOpenedAt = lastOpenedAt,
    readStatus = readStatus,
    queuedAt = queuedAt,
)

fun CollectionWithCount.toDomain() = CollectionSummary(
    id = collection.id,
    name = collection.name,
    itemCount = itemCount,
    description = collection.description,
    iconName = collection.iconName,
    colorHex = collection.colorHex,
    coverPath = collection.coverPath,
)
