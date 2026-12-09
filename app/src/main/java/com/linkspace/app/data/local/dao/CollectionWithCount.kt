package com.linkspace.app.data.local.dao

import androidx.room.Embedded
import com.linkspace.app.data.local.entity.CollectionEntity

data class CollectionWithCount(
    @Embedded val collection: CollectionEntity,
    val itemCount: Int,
)
