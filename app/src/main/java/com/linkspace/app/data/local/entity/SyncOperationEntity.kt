package com.linkspace.app.data.local.entity

import androidx.room.Entity
import com.linkspace.app.core.util.nowMillis

/**
 * Outbox: one row per record that changed and still has to reach the cloud (a later change replaces the row).
 * Database triggers fill it (see SyncSchema), so every write path is covered, including future ones.
 */
@Entity(tableName = "sync_operations", primaryKeys = ["entityType", "entityId"])
data class SyncOperationEntity(
    val entityType: String,
    val entityId: String,
    /** UPSERT or DELETE. */
    val operation: String,
    val attempts: Int = 0,
    val createdAt: Long = nowMillis(),
    val lastError: String? = null,
)

/** Small key/value table for sync state: switches, cursors, migration progress. */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @androidx.room.PrimaryKey val key: String,
    val value: String,
)
