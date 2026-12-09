package com.linkspace.app.feature.profile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.LsSecondaryButton
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.domain.sync.SyncPhase
import com.linkspace.app.feature.library.rememberDateTime

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

enum class Confirm { SignOut, Delete }

@Composable
internal fun Messages(ui: AccountUiState, viewModel: AccountViewModel) {
    val context = LocalContext.current
    LaunchedEffect(ui.messageRes, ui.messageText) {
        val text = ui.messageText ?: ui.messageRes?.let(context::getString)
        if (text != null) { Toast.makeText(context, text, Toast.LENGTH_LONG).show(); viewModel.messageShown() }
    }
}

/** Top card: who you are, whether the library is backed up, and the one main action. Local use never depends on it. */
@Composable
fun AccountHero(modifier: Modifier = Modifier, viewModel: AccountViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current.activity()
    Messages(ui, viewModel)
    val primary = MaterialTheme.colorScheme.primary
    val account = ui.account
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, LinkSpaceTheme.colors.border),
        shadowElevation = 2.dp,
    ) {
        Column(
            Modifier.background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.16f), Color.Transparent))).padding(Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                val name = (account as? AccountState.SignedIn)?.let { it.name ?: it.email }
                Avatar((account as? AccountState.SignedIn)?.photoUrl, name?.firstOrNull())
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        name ?: stringResource(R.string.profile_guest_name),
                        style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    val email = (account as? AccountState.SignedIn)?.takeIf { it.name != null }?.email
                    if (email != null) Muted(email)
                    val (label, tint) = chip(ui)
                    StatusChip(label, tint)
                }
            }
            when (account) {
                AccountState.Unavailable -> Muted(stringResource(R.string.account_unavailable))
                AccountState.Guest -> {
                    Text(stringResource(R.string.profile_back_up_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Muted(stringResource(R.string.profile_back_up_body))
                    LsPrimaryButton(
                        stringResource(R.string.account_connect), onClick = { activity?.let(viewModel::connect) },
                        modifier = Modifier.fillMaxWidth(), enabled = !ui.working && activity != null,
                    )
                }
                is AccountState.SignedIn -> {
                    SyncLine(ui)
                    LsSecondaryButton(
                        stringResource(R.string.account_sync_now), onClick = viewModel::syncNow, icon = Icons.Outlined.Sync,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !ui.working && ui.status.phase != SyncPhase.SYNCING && ui.status.phase != SyncPhase.NEEDS_DECISION,
                    )
                }
            }
        }
    }
}

@Composable
private fun chip(ui: AccountUiState): Pair<String, Color> {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (ui.account !is AccountState.SignedIn) return stringResource(R.string.profile_chip_guest) to muted
    val s = ui.status
    return when (s.phase) {
        SyncPhase.SYNCING, SyncPhase.MIGRATING -> stringResource(R.string.profile_chip_syncing) to MaterialTheme.colorScheme.primary
        SyncPhase.OFFLINE -> stringResource(R.string.profile_chip_offline) to muted
        SyncPhase.ERROR, SyncPhase.NEEDS_DECISION -> stringResource(R.string.profile_chip_attention) to MaterialTheme.colorScheme.error
        else -> if (s.pending > 0) stringResource(R.string.profile_chip_syncing) to MaterialTheme.colorScheme.primary
        else stringResource(R.string.profile_chip_backed_up) to LinkSpaceTheme.colors.success
    }
}

/** Privacy switch, shown only when this build has cloud features. */
@Composable
fun CrashReportsRow(modifier: Modifier = Modifier, viewModel: AccountViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    if (ui.account is AccountState.Unavailable) return
    SettingRow(
        Icons.Outlined.BugReport, stringResource(R.string.account_crash_title), modifier, tint = com.linkspace.app.core.designsystem.theme.AccentViolet,
        subtitle = stringResource(R.string.account_crash_body),
        trailing = { Switch(checked = ui.crashReports, onCheckedChange = viewModel::setCrashReports) },
    )
}

/** Sign out and delete rows, only while signed in. [onConfirm] opens the confirmation dialog. */
@Composable
fun AccountActions(onConfirm: (Confirm) -> Unit, modifier: Modifier = Modifier, viewModel: AccountViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    if (ui.account !is AccountState.SignedIn) return
    val err = MaterialTheme.colorScheme.error
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionLabel(stringResource(R.string.profile_section_account))
        SettingGroup {
            SettingRow(
                androidx.compose.material.icons.Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.account_sign_out),
                subtitle = stringResource(R.string.profile_signout_body), tint = com.linkspace.app.core.designsystem.theme.AccentBlue,
                onClick = { if (!ui.working) onConfirm(Confirm.SignOut) },
            )
        }
        SectionLabel(stringResource(R.string.profile_section_danger))
        SettingGroup {
            SettingRow(
                Icons.Outlined.DeleteForever, stringResource(R.string.account_delete),
                subtitle = stringResource(R.string.profile_delete_body), tint = err, titleColor = err,
                onClick = { if (!ui.working) onConfirm(Confirm.Delete) },
            )
        }
    }
}

/** The merge choice, sign-out and delete confirmations. Placed once on the screen. */
@Composable
fun AccountDialogs(confirm: Confirm?, onDismiss: () -> Unit, viewModel: AccountViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current.activity()
    when (confirm) {
        Confirm.SignOut -> AlertDialog(
            onDismissRequest = { onDismiss() },
            title = { Text(stringResource(R.string.signout_title)) },
            text = { Text(stringResource(R.string.signout_body)) },
            confirmButton = { TextButton(onClick = { onDismiss(); viewModel.signOut() }) { Text(stringResource(R.string.account_sign_out)) } },
            dismissButton = { TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.common_cancel)) } },
        )
        Confirm.Delete -> AlertDialog(
            onDismissRequest = { onDismiss() },
            title = { Text(stringResource(R.string.account_delete_title)) },
            text = { Text(stringResource(R.string.account_delete_body)) },
            confirmButton = {
                TextButton(onClick = { onDismiss(); activity?.let(viewModel::deleteAccount) }) {
                    Text(stringResource(R.string.account_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.common_cancel)) } },
        )
        null -> Unit
    }
}

@Composable
private fun SyncLine(ui: AccountUiState) {
    val s = ui.status
    val text = when (s.phase) {
        SyncPhase.SYNCING -> stringResource(R.string.sync_syncing)
        SyncPhase.MIGRATING -> stringResource(R.string.sync_migrating)
        SyncPhase.OFFLINE -> stringResource(R.string.sync_offline, s.pending)
        SyncPhase.ERROR -> stringResource(R.string.sync_error, s.failed, s.message.orEmpty())
        SyncPhase.NEEDS_DECISION -> stringResource(R.string.sync_needs_decision)
        else -> if (s.pending > 0) stringResource(R.string.sync_waiting, s.pending) else stringResource(R.string.sync_up_to_date)
    }
    val bad = s.phase == SyncPhase.ERROR
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    Muted(s.lastSyncAt?.let { stringResource(R.string.sync_last, rememberDateTime(it)) } ?: stringResource(R.string.sync_never))
}

@Composable
private fun Muted(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Asks what to do when this account already has a cloud library. Shown on any screen, nothing is uploaded or downloaded before the answer. */
@Composable
fun MergeDecisionDialog(viewModel: AccountViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    ui.preview?.takeIf { ui.status.phase == SyncPhase.NEEDS_DECISION }?.let { p ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.merge_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(stringResource(R.string.merge_counts, p.localItems, p.localCollections, p.cloudItems, p.cloudCollections))
                    Text(stringResource(R.string.merge_explain))
                }
            },
            confirmButton = { TextButton(onClick = viewModel::chooseMerge) { Text(stringResource(R.string.merge_confirm)) } },
            dismissButton = { TextButton(onClick = viewModel::declineConnection) { Text(stringResource(R.string.merge_decline)) } },
        )
    }
}
