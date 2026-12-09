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
}
