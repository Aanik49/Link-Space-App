package com.linkspace.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {
    /** Adds a cover image to collections. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE collections ADD COLUMN coverPath TEXT")
        }
    }

    /** Reminder notification state, and indexes for search filters and sorts. Existing rows keep all data. */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE reminders ADD COLUMN notifiedAt INTEGER")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_items_updatedAt ON saved_items (updatedAt)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_items_domain ON saved_items (domain)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_items_type ON saved_items (type)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_items_isArchived ON saved_items (isArchived)")
        }
    }

    /** Replaces the unused M1 outbox with the real one and adds the sync state table. Triggers are installed on open. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE reminders ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE reminders SET updatedAt = createdAt")
            db.execSQL("DROP TABLE IF EXISTS sync_operations")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS sync_operations (entityType TEXT NOT NULL, entityId TEXT NOT NULL, operation TEXT NOT NULL, " +
                    "attempts INTEGER NOT NULL, createdAt INTEGER NOT NULL, lastError TEXT, PRIMARY KEY(entityType, entityId))",
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS sync_meta (`key` TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(`key`))")
        }
    }

    /** Adds link metadata and duplicate-detection columns. Existing rows keep all data. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE saved_items ADD COLUMN normalizedUrl TEXT")
            db.execSQL("ALTER TABLE saved_items ADD COLUMN domain TEXT")
            db.execSQL("ALTER TABLE saved_items ADD COLUMN description TEXT")
            db.execSQL("ALTER TABLE saved_items ADD COLUMN metadataStatus TEXT NOT NULL DEFAULT 'NONE'")
            db.execSQL("ALTER TABLE saved_items ADD COLUMN metadataAttempts INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_items_normalizedUrl ON saved_items (normalizedUrl)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_items_metadataStatus ON saved_items (metadataStatus)")
        }
    }

    /** Reading status and the "Up next" queue. Existing items start as unread and not queued. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE saved_items ADD COLUMN readStatus TEXT NOT NULL DEFAULT 'UNREAD'")
            db.execSQL("ALTER TABLE saved_items ADD COLUMN queuedAt INTEGER")
        }
    }

    /** Saved searches ("smart lists"). Local only. */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS smart_lists (id TEXT NOT NULL, name TEXT NOT NULL, criteria TEXT NOT NULL, " +
                    "createdAt INTEGER NOT NULL, PRIMARY KEY(id))",
            )
        }
    }
}
