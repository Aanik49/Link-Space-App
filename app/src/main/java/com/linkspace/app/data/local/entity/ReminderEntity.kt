package com.linkspace.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis

@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(
            entity = SavedItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("itemId"), Index("remindAt")],
)
data class ReminderEntity(
    @PrimaryKey val id: String = newId(),
    val itemId: String,
    val remindAt: Long,
    val isDone: Boolean = false,
    /** Set when the notification was shown, so a reschedule never shows it twice. */
    val notifiedAt: Long? = null,
    val createdAt: Long = nowMillis(),
    /** Last change, for sync conflict checks. */
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = createdAt,
)
