package com.linkspace.app.domain.sync

/** The kinds of record that sync. Order matters: tags and collections must exist before the items that point at them. */
enum class EntityType(val path: String, val key: String) {
    TAG("tags", "tag"), COLLECTION("collections", "collection"), ITEM("savedItems", "item"), REMINDER("reminders", "reminder");

    companion object {
        fun fromKey(key: String) = entries.first { it.key == key }
    }
}

/** One record as stored in Firestore. [deletedAt] set means a tombstone. */
data class RemoteDoc(
    val id: String,
    val updatedAt: Long,
    val deletedAt: Long?,
    val fields: Map<String, Any?>,
) {
    val isDeleted get() = deletedAt != null
}

data class VersionInfo(val updatedAt: Long, val deleted: Boolean)

/**
 * The conflict policy. One rule set, used by the app and by the Firestore transaction, so both agree.
 *
 *  - Records are compared whole, by `updatedAt` (client clock, milliseconds). Newer wins. Equal means same.
 *  - A deletion is final: a tombstone beats any edit, however new. An old device cannot bring a deleted item back.
 *  - Nothing is ever overwritten silently: a rejected write is reported and the newer remote record is pulled instead.
 *  - The pull cursor uses the server clock (`serverUpdatedAt`), so a wrong phone clock cannot hide changes.
 */
object ConflictPolicy {
    enum class Write { ALLOW, REJECT_REMOTE_NEWER, REJECT_TOMBSTONED }

    fun checkWrite(remote: VersionInfo?, local: VersionInfo): Write = when {
        remote == null -> Write.ALLOW
        local.deleted -> Write.ALLOW
        remote.deleted -> Write.REJECT_TOMBSTONED
        remote.updatedAt > local.updatedAt -> Write.REJECT_REMOTE_NEWER
        else -> Write.ALLOW
    }

    enum class Incoming { INSERT, REPLACE_LOCAL, KEEP_LOCAL_AND_PUSH, DELETE_LOCAL, IGNORE }

    fun incoming(local: VersionInfo?, remote: VersionInfo): Incoming = when {
        remote.deleted -> if (local == null) Incoming.IGNORE else Incoming.DELETE_LOCAL
        local == null -> Incoming.INSERT
        remote.updatedAt > local.updatedAt -> Incoming.REPLACE_LOCAL
        remote.updatedAt < local.updatedAt -> Incoming.KEEP_LOCAL_AND_PUSH
        else -> Incoming.IGNORE
    }
}

sealed interface AccountState {
    /** Firebase is not set up in this build (no google-services.json). The app is local-only. */
    data object Unavailable : AccountState
    data object Guest : AccountState
    data class SignedIn(val uid: String, val name: String?, val email: String?, val photoUrl: String?) : AccountState
}

enum class SyncPhase { OFF, IDLE, SYNCING, OFFLINE, ERROR, NEEDS_DECISION, MIGRATING }

data class SyncStatus(
    val phase: SyncPhase = SyncPhase.OFF,
    val pending: Int = 0,
    val failed: Int = 0,
    val lastSyncAt: Long? = null,
    val message: String? = null,
)

/** What the user sees before the first connection when the account already has a cloud library. */
data class MergePreview(val localItems: Int, val cloudItems: Int, val localCollections: Int, val cloudCollections: Int)
