package com.linkspace.app.feature.profile

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.sync.DeleteAccountResult
import com.linkspace.app.data.sync.SignInResult
import com.linkspace.app.data.sync.SyncRepository
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.domain.sync.MergePreview
import com.linkspace.app.domain.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AccountUiState(
    val account: AccountState = AccountState.Guest,
    val status: SyncStatus = SyncStatus(),
    val preview: MergePreview? = null,
    val crashReports: Boolean = false,
    val working: Boolean = false,
    /** A string resource id or a plain message from the cloud, shown once. */
    val messageRes: Int? = null,
    val messageText: String? = null,
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {
    private val transient = MutableStateFlow(AccountUiState())

    val state: StateFlow<AccountUiState> = combine(
        sync.account, sync.status, sync.mergePreview, preferences.preferences, transient,
    ) { account, status, preview, prefs, t ->
        t.copy(account = account, status = status, preview = preview, crashReports = prefs.crashReports)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState())

    fun connect(activity: Activity) = work {
        when (val r = sync.connect(activity)) {
            SignInResult.Success, SignInResult.Cancelled -> Unit
            is SignInResult.Failed -> say(text = r.message)
        }
    }

    fun chooseMerge() = work { sync.chooseMerge() }
    fun declineConnection() = work { sync.declineConnection() }
    fun syncNow() = work { sync.syncNow() }
    fun signOut() = work { sync.signOut() }
    fun setCrashReports(on: Boolean) { viewModelScope.launch { preferences.setCrashReports(on) } }

    fun deleteAccount(activity: Activity) = work {
        when (val r = sync.deleteAccountAndCloudData(activity)) {
            DeleteAccountResult.Done -> say(res = R.string.account_deleted)
            DeleteAccountResult.NeedsRecentLogin -> say(res = R.string.account_delete_relogin)
            is DeleteAccountResult.Failed -> say(text = r.message)
        }
    }

    fun messageShown() = transient.update { it.copy(messageRes = null, messageText = null) }

    private fun say(res: Int? = null, text: String? = null) = transient.update { it.copy(messageRes = res, messageText = text) }

    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            transient.update { it.copy(working = true) }
            try { block() } finally { transient.update { it.copy(working = false) } }
        }
    }
}
