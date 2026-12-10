package com.linkspace.app.feature.trash

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.feature.data.SubScreenBar
import com.linkspace.app.feature.library.ConfirmDeleteDialog

@Composable
fun TrashScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: TrashViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmOne by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }

    Column(modifier.fillMaxSize()) {
        SubScreenBar(stringResource(R.string.trash_title), onBack)
        val list = entries
        when {
            list == null -> Unit
            list.isEmpty() -> LsEmptyState(Icons.Outlined.DeleteOutline, stringResource(R.string.trash_empty_title), stringResource(R.string.trash_empty_body))
            else -> LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "intro") {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(stringResource(R.string.trash_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.trash_cloud_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { confirmEmpty = true }) {
                            Text(stringResource(R.string.trash_empty_action), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                items(list, key = { it.id }) { e ->
                    LsCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.md)) {
                        Text(e.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                        val deleted = DateUtils.getRelativeTimeSpanString(e.deletedAt, nowMillis(), DateUtils.DAY_IN_MILLIS).toString()
                        val left = if (e.daysLeft <= 0) stringResource(R.string.trash_last_day) else androidx.compose.ui.res.pluralStringResource(R.plurals.trash_days_left, e.daysLeft, e.daysLeft)
                        Text(
                            stringResource(R.string.trash_deleted_on, deleted) + " · " + left,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Row(Modifier.fillMaxWidth().padding(top = Spacing.xs), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { confirmOne = e.id }) { Text(stringResource(R.string.trash_delete_forever), color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { viewModel.restore(e.id) }) { Text(stringResource(R.string.trash_restore)) }
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(stringResource(R.string.trash_empty_confirm_title)) },
            text = { Text(stringResource(R.string.trash_empty_confirm_body, entries?.size ?: 0)) },
            confirmButton = {
                TextButton(onClick = { confirmEmpty = false; viewModel.emptyTrash() }) {
                    Text(stringResource(R.string.trash_empty_action), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmOne?.let { id ->
        ConfirmDeleteDialog(count = 1, onConfirm = { confirmOne = null; viewModel.deleteForever(id) }, onDismiss = { confirmOne = null })
    }
}
