package com.linkspace.app.data.sync

import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.dao.SyncDao
import com.linkspace.app.data.work.SyncScheduler
import com.linkspace.app.domain.sync.AccountState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Turns "something is waiting" into a WorkManager run, without uploading the library on every app start. */
@Singleton
class SyncCoordinator @Inject constructor(
    private val auth: CloudAuth,
    private val dao: SyncDao,
    private val repository: SyncRepository,
    private val scheduler: SyncScheduler,
) {
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        // Signed in at launch: resume unfinished work and pull if the last sync is old. Not a full upload.
        scope.launch {
            (auth.state.value as? AccountState.SignedIn)?.let { user ->
                scheduler.schedulePeriodic()
                val migration = dao.meta("migration")
                val last = dao.meta("lastSyncAt")?.toLongOrNull() ?: 0L
                if (migration != "DONE" || nowMillis() - last > STALE_AFTER) repository.onSignedIn(user.uid)
            }
        }
        // Local edits land in the outbox through database triggers. A short pause batches a burst of edits into one run.
        scope.launch {
            combine(auth.state, dao.observePending(SyncEngine.MAX_ATTEMPTS)) { account, pending -> account to pending }
                .debounce(DEBOUNCE)
                .collect { (account, pending) ->
                    if (account is AccountState.SignedIn && pending > 0 && dao.meta("migration") == "DONE") scheduler.enqueue()
                }
        }
    }

    private companion object {
        const val DEBOUNCE = 3_000L
        const val STALE_AFTER = 15 * 60 * 1000L
    }
}
