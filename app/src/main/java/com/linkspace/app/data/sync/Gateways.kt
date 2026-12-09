package com.linkspace.app.data.sync

import android.app.Activity
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.domain.sync.EntityType
import com.linkspace.app.domain.sync.RemoteDoc
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** A cloud call failed. [transient] means trying again later may work (no network, busy server). */
class CloudException(val transient: Boolean, message: String, cause: Throwable? = null) : Exception(message, cause)

sealed interface SignInResult {
    data object Success : SignInResult
    data object Cancelled : SignInResult
    data class Failed(val message: String) : SignInResult
}

sealed interface DeleteAccountResult {
    data object Done : DeleteAccountResult
    /** Firebase wants a fresh sign-in before it deletes an account. */
    data object NeedsRecentLogin : DeleteAccountResult
    data class Failed(val message: String) : DeleteAccountResult
}

interface CloudAuth {
    val state: StateFlow<AccountState>
    suspend fun signIn(activity: Activity): SignInResult
    suspend fun signOut()
    suspend fun deleteAccount(): DeleteAccountResult
}

enum class PutResult { WRITTEN, REJECTED_REMOTE_NEWER, REJECTED_TOMBSTONED }

class RemotePage(val docs: List<RemoteDoc>, val nextCursor: Long)

/** The cloud database, under users/{uid}. [uid] always comes from the signed-in user, never from user input. */
interface CloudStore {
    suspend fun libraryExists(uid: String): Boolean
    /** Live (not deleted) documents per type. */
    suspend fun counts(uid: String): Map<EntityType, Int>
    suspend fun put(uid: String, type: EntityType, doc: RemoteDoc): PutResult
    /** Documents changed after [cursor] (server time, nanoseconds since the epoch), oldest first. */
    suspend fun page(uid: String, type: EntityType, cursor: Long, limit: Int): RemotePage
    suspend fun writeProfile(uid: String)
    suspend fun deleteAll(uid: String)
}

interface CloudFiles {
    /** Uploads and returns the storage path. */
    suspend fun upload(uid: String, itemId: String, fileName: String, mimeType: String, file: File): String
    suspend fun download(path: String, dest: File)
    suspend fun deleteItemFiles(uid: String, itemId: String)
    suspend fun deleteAll(uid: String)
}
