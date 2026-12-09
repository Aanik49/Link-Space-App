package com.linkspace.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.domain.model.SyncOperationType

/** Outbox row for a future cloud sync. Nothing writes or reads it in Milestone 1. */
@Entity(
    tableName = "sync_operations",
    indices = [Index("createdAt"), Index(value = ["entityType", "entityId"])],
)
data class SyncOperationEntity(
    @PrimaryKey val id: String = newId(),
    val entityType: String,
    val entityId: String,
    val operation: SyncOperationType,
    val payload: String? = null,
    val attempts: Int = 0,
    val createdAt: Long = nowMillis(),
)
