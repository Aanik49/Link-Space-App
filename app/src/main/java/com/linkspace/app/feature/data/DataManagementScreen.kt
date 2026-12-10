package com.linkspace.app.feature.data

import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.theme.AccentAmber
import com.linkspace.app.core.designsystem.theme.AccentBlue
import com.linkspace.app.core.designsystem.theme.AccentViolet
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.data.backup.ExportFormat
import com.linkspace.app.data.backup.StorageUsage
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.feature.profile.AccountActions
import com.linkspace.app.feature.profile.AccountDialogs
import com.linkspace.app.feature.profile.AccountViewModel
import com.linkspace.app.feature.profile.Confirm
import com.linkspace.app.feature.profile.Messages
import com.linkspace.app.feature.profile.SectionLabel
import com.linkspace.app.feature.profile.SettingGroup
import com.linkspace.app.feature.profile.SettingRow
import java.time.LocalDate

/** Back arrow and title, the same bar the other sub screens use. */
@Composable
internal fun SubScreenBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(Spacing.minTouchTarget)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
}

@Composable
fun DataManagementScreen(
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenDuplicates: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DataManagementViewModel = hiltViewModel(),
    accountViewModel: AccountViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val account by accountViewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmAccount by remember { mutableStateOf<Confirm?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    // The user picks the destination or the file in Android's own picker. The app gets access to that one document only.
    val today = remember { LocalDate.now().toString() }
    val pickJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.JSON.mime)) { uri -> if (uri != null) viewModel.export(uri, ExportFormat.JSON) }
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mime)) { uri -> if (uri != null) viewModel.export(uri, ExportFormat.CSV) }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.readBackup(uri) }

    val toast = ui.message?.let { m ->
        if (m.res == R.string.data_cleared && m.text != null) stringResource(m.res, Formatter.formatShortFileSize(context, m.text.toLong())) else stringResource(m.res)
    }
    LaunchedEffect(toast) {
        if (toast != null) { Toast.makeText(context, toast, Toast.LENGTH_SHORT).show(); viewModel.messageShown() }
    }
    Messages(account, accountViewModel)

    Column(modifier.fillMaxSize()) {
        SubScreenBar(stringResource(R.string.data_title), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(stringResource(R.string.data_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            StorageCard(ui.usage)

            SectionLabel(stringResource(R.string.data_section_backup))
            SettingGroup {
                SettingRow(
                    Icons.Outlined.FileUpload, stringResource(R.string.data_export_json), subtitle = stringResource(R.string.data_export_json_body),
                    tint = AccentBlue, onClick = { pickJson.launch("linkspace-backup-$today.json") },
                )
                SettingRow(
                    Icons.Outlined.TableChart, stringResource(R.string.data_export_csv), subtitle = stringResource(R.string.data_export_csv_body),
                    tint = LinkSpaceTheme.colors.success, onClick = { pickCsv.launch("linkspace-items-$today.csv") },
                )
                SettingRow(
                    Icons.Outlined.FileDownload, stringResource(R.string.data_import), subtitle = stringResource(R.string.data_import_body),
                    tint = AccentViolet, onClick = { pickBackup.launch(arrayOf("application/json", "text/plain", "text/*", "application/octet-stream")) },
                )
            }

            val duplicateCount by viewModel.duplicateCount.collectAsStateWithLifecycle()
            SectionLabel(stringResource(R.string.dup_title))
            SettingGroup {
                SettingRow(
                    Icons.Outlined.ContentCopy, stringResource(R.string.dup_row_title),
                    subtitle = if (duplicateCount == 0) stringResource(R.string.dup_row_none) else pluralStringResource(R.plurals.dup_row_count, duplicateCount, duplicateCount),
                    tint = AccentViolet, onClick = onOpenDuplicates,
                )
            }

            val trashCount by viewModel.trashCount.collectAsStateWithLifecycle()
            SectionLabel(stringResource(R.string.trash_title))
            SettingGroup {
                SettingRow(
                    Icons.Outlined.DeleteOutline, stringResource(R.string.trash_row_title),
                    subtitle = if (trashCount == 0) stringResource(R.string.trash_row_empty) else stringResource(R.string.trash_row_count, trashCount),
                    tint = AccentAmber, onClick = onOpenTrash,
                )
            }

            SectionLabel(stringResource(R.string.data_section_cleanup))
            SettingGroup {
                SettingRow(
                    Icons.Outlined.Image, stringResource(R.string.data_clear_thumbs),
                    subtitle = stringResource(R.string.data_clear_thumbs_body, Formatter.formatShortFileSize(context, ui.usage?.thumbnails ?: 0)),
                    tint = AccentAmber, onClick = viewModel::clearThumbnails,
                )
                SettingRow(
                    Icons.Outlined.CleaningServices, stringResource(R.string.data_clear_temp),
                    subtitle = stringResource(R.string.data_clear_temp_body, Formatter.formatShortFileSize(context, ui.usage?.temporary ?: 0)),
                    tint = AccentBlue, onClick = viewModel::clearTemporary,
                )
            }

            SectionLabel(stringResource(R.string.data_section_cloud))
            LsCard {
                Text(
                    stringResource(
                        when (account.account) {
                            AccountState.Unavailable -> R.string.data_cloud_unavailable
                            AccountState.Guest -> R.string.data_cloud_guest
                            is AccountState.SignedIn -> R.string.data_cloud_signed_in
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                )
            }
            AccountActions(onConfirm = { confirmAccount = it })

            SectionLabel(stringResource(R.string.data_section_privacy))
            SettingGroup {
                SettingRow(
                    Icons.Outlined.PrivacyTip, stringResource(R.string.data_privacy_policy), subtitle = stringResource(R.string.data_privacy_policy_body),
                    tint = LinkSpaceTheme.colors.success, onClick = onOpenPrivacy,
                )
            }

            val err = MaterialTheme.colorScheme.error
            SectionLabel(stringResource(R.string.data_section_danger))
            SettingGroup {
                SettingRow(
                    Icons.Outlined.DeleteForever, stringResource(R.string.data_delete_library), subtitle = stringResource(R.string.data_delete_library_body),
                    tint = err, titleColor = err, onClick = { if (!ui.deleting) confirmDelete = true },
                )
            }
        }
    }

    AccountDialogs(confirm = confirmAccount, onDismiss = { confirmAccount = null })

    when (val e = ui.export) {
        is ExportUi.Running -> ProgressDialog(
            title = stringResource(R.string.export_running),
            detail = if (e.total > 0) stringResource(R.string.export_progress, e.done, e.total) else null,
            fraction = if (e.total > 0) e.done / e.total.toFloat() else null,
            onCancel = viewModel::cancelExport,
        )
        is ExportUi.Done -> ResultDialog(
            title = stringResource(R.string.export_done_title),
            body = if (e.format == ExportFormat.JSON) stringResource(R.string.export_done_json, e.report.items, e.report.collections, e.report.tags)
            else stringResource(R.string.export_done_csv, e.report.items),
            onClose = viewModel::exportSeen,
        )
        ExportUi.Failed -> ResultDialog(stringResource(R.string.export_failed_title), stringResource(R.string.export_failed_body), viewModel::exportSeen, isError = true)
        ExportUi.Idle -> Unit
    }

    when (val i = ui.import) {
        ImportUi.Reading -> ProgressDialog(stringResource(R.string.import_reading), null, null, onCancel = null)
        ImportUi.Importing -> ProgressDialog(stringResource(R.string.import_importing), null, null, onCancel = null)
        is ImportUi.Preview -> ImportPreviewDialog(i.preview, onConfirm = viewModel::confirmImport, onCancel = viewModel::importSeen)
        is ImportUi.Done -> ResultDialog(
            stringResource(R.string.import_done_title),
            stringResource(R.string.import_done_body, i.stats.itemsToAdd, i.stats.collectionsToAdd, i.stats.tagsToAdd, i.stats.itemsDuplicate),
            viewModel::importSeen,
        )
        is ImportUi.Failed -> ResultDialog(
            stringResource(R.string.import_failed_title),
            if (i.arg != null) stringResource(i.reason, i.arg) else stringResource(i.reason),
            viewModel::importSeen, isError = true,
        )
        ImportUi.Idle -> Unit
    }

    if (confirmDelete) {
        DeleteLibraryDialog(
            itemCount = ui.usage?.items ?: 0,
            signedIn = account.account is AccountState.SignedIn,
            onExport = { confirmDelete = false; pickJson.launch("linkspace-backup-$today.json") },
            onConfirm = { confirmDelete = false; viewModel.deleteLibrary() },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun StorageCard(usage: StorageUsage?) {
    val context = LocalContext.current
    val parts = listOf(
        Triple(R.string.data_storage_records, usage?.database ?: 0L, AccentBlue),
        Triple(R.string.data_storage_files, usage?.originalFiles ?: 0L, LinkSpaceTheme.colors.success),
        Triple(R.string.data_storage_thumbs, usage?.thumbnails ?: 0L, AccentAmber),
        Triple(R.string.data_storage_temp, usage?.temporary ?: 0L, AccentViolet),
    )
    val total = parts.sumOf { it.second }
    LsCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.data_section_storage), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.data_storage_total, Formatter.formatShortFileSize(context, total)), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        // One bar, four colors: records, original files, thumbnails, temporary files.
        Row(Modifier.fillMaxWidth().padding(top = Spacing.md).height(10.dp).clip(RoundedCornerShape(5.dp)).background(LinkSpaceTheme.colors.border)) {
            if (total > 0) parts.forEach { (_, bytes, color) -> if (bytes > 0) Box(Modifier.weight(bytes.toFloat()).fillMaxSize().background(color)) }
        }
        Column(Modifier.padding(top = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            parts.forEach { (label, bytes, color) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                    Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(Formatter.formatShortFileSize(context, bytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (usage != null) {
            Text(stringResource(R.string.data_storage_counts, usage.items, usage.attachments), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.md))
        }
        Text(stringResource(R.string.data_storage_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.xs))
    }
}

@Composable
private fun ProgressDialog(title: String, detail: String?, fraction: Float?, onCancel: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                if (fraction != null) LinearProgressIndicator(progress = { fraction }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun ResultDialog(title: String, body: String, onClose: () -> Unit, isError: Boolean = false) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_ok)) } },
    )
}

@Composable
private fun DeleteLibraryDialog(itemCount: Int, signedIn: Boolean, onExport: () -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var understood by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_lib_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(if (signedIn) stringResource(R.string.delete_lib_body_cloud) else stringResource(R.string.delete_lib_body_guest, itemCount))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = understood, onCheckedChange = { understood = it })
                    Text(stringResource(R.string.delete_lib_ack), style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = onExport) { Text(stringResource(R.string.delete_lib_export)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = understood) { Text(stringResource(R.string.delete_lib_confirm), color = if (understood) MaterialTheme.colorScheme.error else Color.Unspecified) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
