package com.linkspace.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis

@Entity(
    tableName = "tags",
    indices = [Index(value = ["normalizedName"], unique = true)],
)
data class TagEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    /** Lower-cased, trimmed name. Unique, so "Design" and "design" are one tag. */
    val normalizedName: String = name.trim().lowercase(),
    val createdAt: Long = nowMillis(),
)
