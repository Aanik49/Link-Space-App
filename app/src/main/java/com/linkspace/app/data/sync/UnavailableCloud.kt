package com.linkspace.app.data.sync

import android.app.Activity
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.domain.sync.EntityType
import com.linkspace.app.domain.sync.RemoteDoc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Stands in for Firebase when the build has no configuration. Every call says so; nothing pretends to work. */
class UnavailableCloud : CloudAuth, CloudStore, CloudFiles {
    override val state: StateFlow<AccountState> = MutableStateFlow(AccountState.Unavailable)
    private fun no(): Nothing = throw CloudException(false, "Cloud backup is not set up in this build")

    override suspend fun signIn(activity: Activity): SignInResult = SignInResult.Failed("Cloud backup is not set up in this build")
    override suspend fun signOut() = Unit
    override suspend fun deleteAccount(): DeleteAccountResult = DeleteAccountResult.Failed("Cloud backup is not set up in this build")

    override suspend fun libraryExists(uid: String) = no()
    override suspend fun counts(uid: String): Map<EntityType, Int> = no()
    override suspend fun put(uid: String, type: EntityType, doc: RemoteDoc): PutResult = no()
    override suspend fun page(uid: String, type: EntityType, cursor: Long, limit: Int): RemotePage = no()
    override suspend fun writeProfile(uid: String) = no()
    override suspend fun deleteAll(uid: String) = no()

    override suspend fun upload(uid: String, itemId: String, fileName: String, mimeType: String, file: File): String = no()
    override suspend fun download(path: String, dest: File) = no()
    override suspend fun deleteItemFiles(uid: String, itemId: String) = no()
}
