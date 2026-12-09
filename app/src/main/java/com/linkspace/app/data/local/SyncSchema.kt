package com.linkspace.app.data.local

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Triggers that queue changes for the cloud. They only fire while sync is enabled and not suppressed.
 * Suppression is how changes that arrive FROM the cloud are applied without being sent straight back.
 */
object SyncSchema {
    const val ENABLED = "enabled"
    const val SUPPRESS = "suppress"

    private const val ON = "COALESCE((SELECT value FROM sync_meta WHERE key='enabled'),'0')='1' AND COALESCE((SELECT value FROM sync_meta WHERE key='suppress'),'0')='0'"
    private const val NOW = "CAST(strftime('%s','now') AS INTEGER)*1000"

    private fun queue(type: String, id: String, op: String) =
        "INSERT OR REPLACE INTO sync_operations(entityType, entityId, operation, attempts, createdAt, lastError) VALUES('$type', $id, '$op', 0, $NOW, NULL);"

    private fun trigger(name: String, event: String, table: String, extra: String, body: String) =
        "CREATE TRIGGER IF NOT EXISTS $name AFTER $event ON $table WHEN $ON$extra BEGIN $body END"

    val statements: List<String> = buildList {
        for ((table, type) in listOf("saved_items" to "item", "collections" to "collection", "tags" to "tag", "reminders" to "reminder")) {
            add(trigger("sync_${table}_ins", "INSERT", table, "", queue(type, "NEW.id", "UPSERT")))
            add(trigger("sync_${table}_upd", "UPDATE", table, "", queue(type, "NEW.id", "UPSERT")))
            add(trigger("sync_${table}_del", "DELETE", table, "", queue(type, "OLD.id", "DELETE")))
        }
        // A membership change edits the item's document. The EXISTS guard skips the cascade when the item itself is going away.
        for ((table, _) in listOf("item_collection" to 0, "item_tag" to 0)) {
            val alive = " AND EXISTS (SELECT 1 FROM saved_items WHERE id = %s.itemId)"
            add(trigger("sync_${table}_ins", "INSERT", table, alive.format("NEW"), queue("item", "NEW.itemId", "UPSERT")))
            add(trigger("sync_${table}_del", "DELETE", table, alive.format("OLD"), queue("item", "OLD.itemId", "UPSERT")))
        }
    }

    fun install(db: SupportSQLiteDatabase) = statements.forEach(db::execSQL)

    /** Reinstalls the triggers on every open (IF NOT EXISTS), so fresh installs, migrations and test databases all have them. */
    val callback = object : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) = install(db)
    }
}
