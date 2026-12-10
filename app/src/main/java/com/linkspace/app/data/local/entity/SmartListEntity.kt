package com.linkspace.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis

/** A saved search. [criteria] is the JSON written by SmartListCodec. */
@Entity(tableName = "smart_lists")
data class SmartListEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val criteria: String,
    val createdAt: Long = nowMillis(),
)
