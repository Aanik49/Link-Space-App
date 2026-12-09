package com.linkspace.app.data.sync

import android.app.Activity
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.SyncDao
import com.linkspace.app.data.work.SyncScheduler
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.domain.sync.MergePreview
import com.linkspace.app.domain.sync.SyncPhase
import com.linkspace.app.domain.sync.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The sign-in, first-connection and sync state machine. Progress lives in `sync_meta`, so an interrupted run
 * resumes where it stopped. Local data is never deleted by any step here.
 *
 * migration: (none) -> UPLOADING (cloud empty) or NEEDS_DECISION (cloud has data) -> MERGING -> DONE
 */
@Singleton
class SyncRepository @Inject constructor(
    private val auth: CloudAuth,
    private val store: CloudStore,
    private val files: CloudFiles,
    private val engine: SyncEngine,
    private val dao: SyncDao,
    private val scheduler: SyncScheduler,
) {
    val account: StateFlow<AccountState> = auth.state
    private val busy = MutableStateFlow(false)

    val status: Flow<SyncStatus> = combine(
        auth.state, dao.observeAllMeta(), dao.observePending(SyncEngine.MAX_ATTEMPTS), dao.observeFailed(SyncEngine.MAX_ATTEMPTS), busy,
    ) { account, metaRows, pending, failed, isBusy ->
        val meta = metaRows.associate { it.key to it.value }
        val migration = meta["migration"]
        val error = meta["lastError"]
        val phase = when {
            account !is AccountState.SignedIn -> SyncPhase.OFF
            migration == "NEEDS_DECISION" -> SyncPhase.NEEDS_DECISION
            isBusy -> if (migration == "DONE") SyncPhase.SYNCING else SyncPhase.MIGRATING
            error?.startsWith(OFFLINE) == true -> SyncPhase.OFFLINE
            failed > 0 || error != null -> SyncPhase.ERROR
            migration != "DONE" -> SyncPhase.MIGRATING
            else -> SyncPhase.IDLE
        }
        SyncStatus(phase, pending, failed, meta["lastSyncAt"]?.toLongOrNull(), error?.removePrefix(OFFLINE))
    }

    val mergePreview: Flow<MergePreview?> = dao.observeMeta("preview").map { raw ->
        raw?.split('|')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 4 }?.let { MergePreview(it[0], it[1], it[2], it[3]) }
    }

    suspend fun connect(activity: Activity): SignInResult {
        val result = auth.signIn(activity)
        if (result is SignInResult.Success) (auth.state.value as? AccountState.SignedIn)?.let { onSignedIn(it.uid) }
        return result
    }

    /** Also called at app start: a signed-in user with unfinished work picks it up again. */
    suspend fun onSignedIn(uid: String) {
        val known = engine.meta("uid")
        if (known != null && known != uid) engine.resetState() // a different account: start its own bookkeeping, keep the library
        if (known != uid) engine.setMeta("uid", uid)
        scheduler.schedulePeriodic()
        scheduler.enqueue()
    }

    /** The user chose to merge both libraries. */
    suspend fun chooseMerge() {
        engine.setMeta("migration", "MERGING")
        scheduler.enqueue()
    }

    /** The user chose not to connect. The device library is untouched. */
    suspend fun declineConnection() = signOut()

    suspend fun syncNow() {
        engine.resetFailures()
        scheduler.enqueue()
    }

    suspend fun signOut() {
        scheduler.cancelAll()
        engine.resetState()
        auth.signOut()
    }

    /**
     * Deletes the cloud library, the uploaded files and the Firebase account. This device's library stays as it is.
     * The user signs in again first, so Firebase accepts the deletion; the account must be the same one.
     */
    suspend fun deleteAccountAndCloudData(activity: Activity): DeleteAccountResult {
        val uid = (auth.state.value as? AccountState.SignedIn)?.uid ?: return DeleteAccountResult.Failed("Not signed in")
        scheduler.cancelAll()
        when (val fresh = auth.signIn(activity)) {
            is SignInResult.Failed -> return DeleteAccountResult.Failed(fresh.message)
            SignInResult.Cancelled -> return DeleteAccountResult.Failed("Cancelled")
            SignInResult.Success -> Unit
        }
        if ((auth.state.value as? AccountState.SignedIn)?.uid != uid) return DeleteAccountResult.Failed("Choose the same Google account")
        try {
            if (CloudConfig.fileSync) files.deleteAll(uid)
            store.deleteAll(uid)
        } catch (e: CloudException) {
            return DeleteAccountResult.Failed(e.message ?: "Could not delete cloud data")
        }
        // Check that the cloud really is empty before the account (and with it the access to retry) is removed.
        try {
            if (store.libraryExists(uid)) return DeleteAccountResult.Failed("Some cloud data could not be removed. Try again.")
        } catch (e: CloudException) {
            return DeleteAccountResult.Failed(e.message ?: "Could not check the cloud data")
        }
        val result = auth.deleteAccount()
        if (result is DeleteAccountResult.Done) engine.resetState()
        return result
    }

    /** One WorkManager run. Returns false to ask for a retry with backoff. */
    suspend fun run(): Boolean {
        val uid = (auth.state.value as? AccountState.SignedIn)?.uid ?: return true
        busy.value = true
        try {
            var guard = 0
            while (guard++ < 6) {
                when (engine.meta("migration")) {
                    null -> {
                        val preview = engine.inspect(uid)
                        if (preview == null) engine.setMeta("migration", "UPLOADING") else {
                            engine.setMeta("preview", "${preview.localItems}|${preview.cloudItems}|${preview.localCollections}|${preview.cloudCollections}")
                            engine.setMeta("migration", "NEEDS_DECISION")
                            return true
                        }
                    }
                    "NEEDS_DECISION" -> return true
                    "UPLOADING" -> if (!upload(uid)) return false
                    "MERGING" -> {
                        if (engine.meta("mergePulled") != "1") {
                            engine.pull(uid, merge = true)
                            engine.setMeta("mergePulled", "1")
                        }
                        if (!upload(uid)) return false
                    }
                    else -> {
                        engine.push(uid)
                        engine.pull(uid)
                        engine.push(uid) // answers anything the pull asked us to send back
                        engine.setMeta("lastSyncAt", nowMillis().toString())
                        engine.clearError()
                        return true
                    }
                }
            }
            return true
        } catch (e: CloudException) {
            engine.setMeta("lastError", (if (e.transient) OFFLINE else "") + (e.message ?: "Sync failed"))
            return !e.transient
        } finally {
            busy.value = false
        }
    }

    private suspend fun upload(uid: String): Boolean {
        store.writeProfile(uid)
        engine.setRecording(true)
        engine.enqueueEverything()
        val report = engine.push(uid)
        if (report.failed == 0 && engine.verify(uid)) {
            engine.setMeta("migration", "DONE")
            engine.setMeta("lastSyncAt", nowMillis().toString())
            engine.clearError()
            return true
        }
        engine.setMeta("lastError", "Some items could not be uploaded yet")
        return false
    }

    private companion object { const val OFFLINE = "offline:" }
}
