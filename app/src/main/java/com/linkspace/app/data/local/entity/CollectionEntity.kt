package com.linkspace.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis

@Entity(
    tableName = "collections",
    indices = [Index("sortOrder"), Index("deletedAt")],
)
data class CollectionEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val description: String? = null,
    val colorHex: String? = null,
    val iconName: String? = null,
    /** Cover image path relative to the app files directory (covers/<id>/name.jpg). */
    val coverPath: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)
