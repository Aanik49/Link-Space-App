package com.linkspace.app.data.sync.firebase

import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.linkspace.app.data.sync.CloudException
import com.linkspace.app.data.sync.CloudStore
import com.linkspace.app.data.sync.PutResult
import com.linkspace.app.data.sync.RemotePage
import com.linkspace.app.domain.sync.ConflictPolicy
import com.linkspace.app.domain.sync.EntityType
import com.linkspace.app.domain.sync.RemoteDoc
import com.linkspace.app.domain.sync.VersionInfo
import kotlinx.coroutines.tasks.await

/** Firestore under users/{uid}. The server clock (`serverUpdatedAt`) orders the pull; the app clock only decides conflicts. */
class FirestoreCloudStore : CloudStore {
    private val db get() = FirebaseFirestore.getInstance()
    private fun user(uid: String) = db.collection("users").document(uid)
    private fun col(uid: String, type: EntityType) = user(uid).collection(type.path)

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: FirebaseFirestoreException) {
        throw CloudException(transient(e.code), e.message ?: e.code.name, e)
    } catch (e: com.google.firebase.FirebaseNetworkException) {
        throw CloudException(true, "No network", e)
    }

    private fun transient(code: FirebaseFirestoreException.Code) = when (code) {
        FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        FirebaseFirestoreException.Code.ABORTED, FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
        FirebaseFirestoreException.Code.CANCELLED, FirebaseFirestoreException.Code.INTERNAL -> true
        else -> false
    }

    override suspend fun libraryExists(uid: String): Boolean = guard {
        user(uid).collection("profile").document("main").get().await().exists() ||
            !col(uid, EntityType.ITEM).limit(1).get().await().isEmpty
    }

    override suspend fun counts(uid: String): Map<EntityType, Int> = guard {
        EntityType.entries.associateWith { type ->
            col(uid, type).whereEqualTo("deletedAt", null).count().get(AggregateSource.SERVER).await().count.toInt()
        }
    }

    override suspend fun put(uid: String, type: EntityType, doc: RemoteDoc): PutResult = guard {
        val ref = col(uid, type).document(doc.id)
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            val remote = if (snap.exists()) VersionInfo(snap.getLong("updatedAt") ?: 0L, snap.get("deletedAt") != null) else null
            when (ConflictPolicy.checkWrite(remote, VersionInfo(doc.updatedAt, doc.isDeleted))) {
                ConflictPolicy.Write.ALLOW -> {
                    tx.set(ref, doc.fields + ("serverUpdatedAt" to FieldValue.serverTimestamp()))
                    PutResult.WRITTEN
                }
                ConflictPolicy.Write.REJECT_REMOTE_NEWER -> PutResult.REJECTED_REMOTE_NEWER
                ConflictPolicy.Write.REJECT_TOMBSTONED -> PutResult.REJECTED_TOMBSTONED
            }
        }.await()
    }

    override suspend fun page(uid: String, type: EntityType, cursor: Long, limit: Int): RemotePage = guard {
        val from = Timestamp(Math.floorDiv(cursor, NANOS), Math.floorMod(cursor, NANOS).toInt())
        val snap = col(uid, type).whereGreaterThan("serverUpdatedAt", from).orderBy("serverUpdatedAt", Query.Direction.ASCENDING).limit(limit.toLong()).get().await()
        var next = cursor
        val docs = snap.documents.mapNotNull { d ->
            val at = d.getTimestamp("serverUpdatedAt") ?: return@mapNotNull null
            next = maxOf(next, at.seconds * NANOS + at.nanoseconds)
            val data = d.data ?: return@mapNotNull null
            RemoteDoc(d.id, (data["updatedAt"] as? Number)?.toLong() ?: 0L, (data["deletedAt"] as? Number)?.toLong(), data - "serverUpdatedAt")
        }
        RemotePage(docs, next)
    }

    override suspend fun writeProfile(uid: String) = guard {
        user(uid).collection("profile").document("main")
            .set(mapOf("createdAt" to FieldValue.serverTimestamp(), "schemaVersion" to 1L), com.google.firebase.firestore.SetOptions.merge()).await()
        Unit
    }

    /** Removes every document under users/{uid}, in batches. */
    override suspend fun deleteAll(uid: String) = guard {
        for (name in EntityType.entries.map { it.path } + listOf("profile", "settings")) {
            while (true) {
                val snap = user(uid).collection(name).limit(400).get().await()
                if (snap.isEmpty) break
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
        user(uid).delete().await()
        Unit
    }

    private companion object { const val NANOS = 1_000_000_000L }
}
