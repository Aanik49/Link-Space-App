package com.linkspace.app.feature.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.data.backup.ImportPreview

/** What the import will do, before anything is written. The user confirms or cancels. */
@Composable
internal fun ImportPreviewDialog(preview: ImportPreview, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val s = preview.stats
    val b = preview.backup
    val nothingNew = s.itemsToAdd + s.collectionsToAdd + s.tagsToAdd == 0
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.import_preview_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(R.string.import_preview_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.padding(top = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Line(R.string.import_row_add, s.itemsToAdd, strong = true)
                    Line(R.string.import_row_dupe, s.itemsDuplicate)
                    if (s.itemsRejected > 0) Line(R.string.import_row_invalid, s.itemsRejected, warn = true)
                    Line(R.string.import_row_collections, s.collectionsToAdd)
                    if (s.collectionsExisting > 0) Line(R.string.import_row_collections_existing, s.collectionsExisting)
                    Line(R.string.import_row_tags, s.tagsToAdd)
                    if (s.tagsExisting > 0) Line(R.string.import_row_tags_existing, s.tagsExisting)
                    Line(R.string.import_row_collection_links, s.collectionLinks)
                    Line(R.string.import_row_tag_links, s.tagLinks)
                    Line(R.string.import_row_reminders, s.remindersToAdd)
                }
                if (s.remindersSkipped > 0) Note(stringResource(R.string.import_note_reminders, s.remindersSkipped))
                if (s.attachmentsMissing > 0) Note(stringResource(R.string.import_note_files, s.attachmentsMissing))
                b.migratedFrom?.let { Note(stringResource(R.string.import_note_upgraded, it)) }
                if (b.ignoredFields.isNotEmpty()) Note(stringResource(R.string.import_note_ignored, b.ignoredFields.take(6).joinToString(", ")))
                if (b.adjusted > 0) Note(stringResource(R.string.import_note_adjusted, b.adjusted))
                if (b.orphanRelations > 0) Note(stringResource(R.string.import_note_orphans, b.orphanRelations))
                if (b.rejected.isNotEmpty()) {
                    Note(stringResource(R.string.import_note_rejected))
                    b.rejected.take(5).forEach { Note("${it.section} #${it.position + 1}: ${it.reason}", indent = true) }
                }
                if (nothingNew) Text(stringResource(R.string.import_nothing_new), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = { if (!nothingNew) TextButton(onClick = onConfirm) { Text(stringResource(R.string.import_confirm, s.itemsToAdd)) } else TextButton(onClick = onCancel) { Text(stringResource(R.string.common_ok)) } },
        dismissButton = { if (!nothingNew) TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun Line(label: Int, value: Int, strong: Boolean = false, warn: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value.toString(), style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = when { warn && value > 0 -> MaterialTheme.colorScheme.error; strong -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurface },
        )
    }
}

@Composable
private fun Note(text: String, indent: Boolean = false) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = if (indent) Modifier.padding(start = 12.dp) else Modifier)
}
