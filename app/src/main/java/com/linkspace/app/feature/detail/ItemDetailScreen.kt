package com.linkspace.app.feature.detail

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.lsChipColors
import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.LsSecondaryButton
import com.linkspace.app.core.designsystem.components.lsFieldColors
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.SavedItem
import com.linkspace.app.feature.library.CollectionPickerSheet
import com.linkspace.app.feature.library.ItemOpener
import com.linkspace.app.feature.library.TagSheet
import com.linkspace.app.feature.library.iconFor
import com.linkspace.app.feature.library.labelFor
import com.linkspace.app.feature.library.rememberDateTime
import com.linkspace.app.feature.reminder.ReminderSheet
import com.linkspace.app.feature.reminder.rememberNotificationPermissionRequester
import com.linkspace.app.feature.reminder.rememberNotificationsAllowed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class Sheet { Collections, Tags, Title, Note, Reminder }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemDetailScreen(
    onBack: () -> Unit,
    onOpenReader: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ItemDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<Sheet?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    when (val s = state) {
        DetailState.Loading -> Column(modifier.fillMaxSize()) { BackRow(onBack) }
        DetailState.Missing -> Column(modifier.fillMaxSize()) {
            BackRow(onBack)
            LsEmptyState(Icons.Outlined.Archive, stringResource(R.string.detail_missing), "")
        }
        is DetailState.Ready -> {
            val library = s.detail.library
            val item = library.item
            var menu by remember { mutableStateOf(false) }

            Column(modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(Spacing.minTouchTarget)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Text(
                        stringResource(R.string.detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    IconButton(onClick = { viewModel.setFavorite(!item.isFavorite) }, modifier = Modifier.size(Spacing.minTouchTarget)) {
                        Icon(
                            if (item.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = stringResource(if (item.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
                            tint = if (item.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { ItemOpener.share(context, item) }, modifier = Modifier.size(Spacing.minTouchTarget)) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.detail_share))
                    }
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(Spacing.minTouchTarget)) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (item.isArchived) R.string.action_unarchive else R.string.action_archive)) },
                                leadingIcon = { Icon(if (item.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, null) },
                                onClick = { menu = false; viewModel.setArchived(!item.isArchived) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_trash), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; viewModel.delete(onBack) },
                            )
                        }
                    }
                }

                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen)
                        .padding(bottom = Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                    Preview(item)
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(item.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Icon(iconFor(item.type), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(
                                listOfNotNull(stringResource(labelFor(item.type)), item.domain).joinToString(" · "),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.isArchived) {
                            Text(stringResource(R.string.detail_archived_badge), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    ActionRow(item, onEditTitle = { sheet = Sheet.Title }, onOpened = viewModel::markOpened)

                    Section(stringResource(R.string.read_status_label)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            listOf(
                                ReadStatus.UNREAD to R.string.read_unread,
                                ReadStatus.READING to R.string.read_reading,
                                ReadStatus.DONE to R.string.read_done,
                            ).forEach { (status, label) ->
                                FilterChip(
                                    selected = item.readStatus == status,
                                    onClick = { viewModel.setReadStatus(status) },
                                    label = { Text(stringResource(label)) },
                                    colors = lsChipColors(),
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            if (item.readStatus != ReadStatus.DONE) {
                                TextButton(onClick = { viewModel.setQueued(item.queuedAt == null) }) {
                                    Text(stringResource(if (item.queuedAt == null) R.string.read_queue else R.string.read_unqueue))
                                }
                            }
                            if (!item.note.isNullOrBlank()) {
                                TextButton(onClick = { onOpenReader(item.id) }) { Text(stringResource(R.string.read_open_reader)) }
                            }
                        }
                        Muted(stringResource(R.string.read_local_note))
                    }

                    if (item.url != null) {
                        Section(stringResource(R.string.detail_url)) {
                            Text(item.url, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                            TextButton(
                                onClick = {
                                    ItemOpener.copy(context, item.url)
                                    Toast.makeText(context, R.string.detail_url_copied, Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.height(Spacing.minTouchTarget),
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.detail_copy_url), modifier = Modifier.padding(start = Spacing.sm))
                            }
                        }
                        Text(
                            stringResource(R.string.detail_link_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.surface).padding(Spacing.md),
                        )
                    } else if (item.localPath != null) {
                        Text(stringResource(R.string.detail_file_notice), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    if (!item.description.isNullOrBlank()) {
                        Text(item.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Section(stringResource(R.string.detail_note), action = stringResource(R.string.detail_edit_note), onAction = { sheet = Sheet.Note }) {
                        Text(
                            item.note?.takeIf { it.isNotBlank() } ?: stringResource(R.string.detail_note_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (item.note.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                        )
                    }

                    Section(stringResource(R.string.detail_collections), action = stringResource(R.string.detail_change), onAction = { sheet = Sheet.Collections }) {
                        if (library.collections.isEmpty()) {
                            Muted(stringResource(R.string.detail_collections_none))
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                library.collections.forEach { ReadOnlyChip(it.name) }
                            }
                        }
                    }

                    Section(stringResource(R.string.detail_tags), action = stringResource(R.string.detail_change), onAction = { sheet = Sheet.Tags }) {
                        if (library.tags.isEmpty()) {
                            Muted(stringResource(R.string.detail_tags_none))
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                library.tags.forEach { ReadOnlyChip("#$it") }
                            }
                        }
                    }

                    Section(stringResource(R.string.detail_reminder)) {
                        val reminder = s.detail.reminders.firstOrNull()
                        val allowed by rememberNotificationsAllowed()
                        val appOn by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
                        val ask = rememberNotificationPermissionRequester {}
                        if (reminder == null) {
                            Muted(stringResource(R.string.detail_reminder_none))
                        } else {
                            Text(
                                stringResource(if (reminder.isDone) R.string.detail_reminder_done else R.string.detail_reminder_at, rememberDateTime(reminder.remindAt)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            TextButton(onClick = { sheet = Sheet.Reminder }) {
                                Text(stringResource(if (reminder == null || reminder.isDone) R.string.reminder_set else R.string.reminder_edit))
                            }
                            if (reminder != null && !reminder.isDone) {
                                TextButton(onClick = { viewModel.completeReminder(reminder.id) }) { Text(stringResource(R.string.reminder_done)) }
                            }
                            if (reminder != null) {
                                TextButton(onClick = { viewModel.cancelReminder(reminder.id) }) { Text(stringResource(R.string.reminder_cancel)) }
                            }
                        }
                        if (reminder != null && !reminder.isDone && (!allowed || !appOn)) {
                            Muted(stringResource(R.string.reminder_off_warning))
                            if (!allowed) TextButton(onClick = ask) { Text(stringResource(R.string.reminder_enable)) }
                        }
                    }

                    Section(stringResource(R.string.detail_saved)) { Text(rememberDateTime(item.createdAt), style = MaterialTheme.typography.bodyMedium) }
                    Section(stringResource(R.string.detail_last_opened)) {
                        val opened = item.lastOpenedAt
                        if (opened == null) Muted(stringResource(R.string.detail_never_opened)) else Text(rememberDateTime(opened), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            when (sheet) {
                Sheet.Collections -> CollectionPickerSheet(
                    title = stringResource(R.string.change_collections_title),
                    collections = s.collections,
                    initialSelected = library.collections.map { it.id }.toSet(),
                    onConfirm = { viewModel.setCollections(it); sheet = null },
                    onDismiss = { sheet = null },
                    onCreateCollection = viewModel::createCollection,
                )
                Sheet.Tags -> TagSheet(
                    currentTags = library.tags,
                    allTags = s.tagNames,
                    onConfirm = { add, remove -> viewModel.updateTags(add, remove); sheet = null },
                    onDismiss = { sheet = null },
                )
                Sheet.Title -> TextEditDialog(
                    title = stringResource(R.string.detail_edit_title),
                    label = stringResource(R.string.detail_title_label),
                    initial = item.title,
                    singleLine = true,
                    allowBlank = false,
                    onSave = { viewModel.updateTitle(it); sheet = null },
                    onDismiss = { sheet = null },
                )
                Sheet.Note -> TextEditDialog(
                    title = stringResource(R.string.detail_edit_note),
                    label = stringResource(R.string.detail_note_label),
                    initial = item.note.orEmpty(),
                    singleLine = false,
                    allowBlank = true,
                    onSave = { viewModel.updateNote(it); sheet = null },
                    onDismiss = { sheet = null },
                )
                Sheet.Reminder -> {
                    val minute by viewModel.reminderMinute.collectAsStateWithLifecycle()
                    val allowed by rememberNotificationsAllowed()
                    val ask = rememberNotificationPermissionRequester {}
                    ReminderSheet(
                        reminderMinute = minute,
                        // Ask for notification access only now, when the user has just chosen a time.
                        onPick = { viewModel.setReminder(it); sheet = null; if (!allowed) ask() },
                        onDismiss = { sheet = null },
                    )
                }
                null -> Unit
            }
        }
    }
}

@Composable
private fun BackRow(onBack: () -> Unit) {
    IconButton(onClick = onBack, modifier = Modifier.padding(Spacing.sm).size(Spacing.minTouchTarget)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
}

@Composable
private fun Muted(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Section(title: String, action: String? = null, onAction: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (action != null && onAction != null) {
                TextButton(onClick = onAction, modifier = Modifier.height(Spacing.minTouchTarget)) { Text(action) }
            }
        }
        content()
    }
}

@Composable
private fun ActionRow(item: SavedItem, onEditTitle: () -> Unit, onOpened: () -> Unit) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
        if (item.url != null || item.localPath != null) {
            LsPrimaryButton(
                text = stringResource(if (item.url != null) R.string.detail_open_link else R.string.detail_open_file),
                onClick = { ItemOpener.open(context, item); onOpened() },
                modifier = Modifier.weight(1f),
            )
        }
        LsSecondaryButton(text = stringResource(R.string.detail_edit_title), onClick = onEditTitle, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Preview(item: SavedItem) {
    val context = LocalContext.current
    val shape = MaterialTheme.shapes.medium
    val base = Modifier.fillMaxWidth().height(200.dp).clip(shape).background(LinkSpaceTheme.colors.elevated)
    val file = item.localPath?.let { File(context.filesDir, it) }
    when {
        item.type == ItemType.IMAGE && file != null ->
            AsyncImage(file, contentDescription = item.title, contentScale = ContentScale.Fit, modifier = base)
        item.type == ItemType.PDF && file != null -> PdfPreview(file, base, item.title)
        item.thumbnailUri != null ->
            AsyncImage(item.thumbnailUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = base)
        else -> Box(base, contentAlignment = Alignment.Center) {
            Icon(iconFor(item.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        }
    }
}

/** First page of a stored PDF. Falls back to the type icon when the file cannot be rendered. */
@Composable
private fun PdfPreview(file: File, modifier: Modifier, title: String) {
    val bitmap by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        if (renderer.pageCount == 0) return@use null
                        renderer.openPage(0).use { page ->
                            val width = 800
                            val height = (width * page.height / page.width.toFloat()).toInt().coerceAtLeast(1)
                            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                                it.eraseColor(android.graphics.Color.WHITE)
                                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                }
            }.getOrNull()
        }
    }
    val current = bitmap
    if (current != null) {
        androidx.compose.foundation.Image(current.asImageBitmap(), contentDescription = title, contentScale = ContentScale.Fit, modifier = modifier)
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(iconFor(ItemType.PDF), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        }
    }
}

@Composable
private fun TextEditDialog(
    title: String,
    label: String,
    initial: String,
    singleLine: Boolean,
    allowBlank: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = singleLine,
                minLines = if (singleLine) 1 else 4,
                colors = lsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = allowBlank || text.isNotBlank(), modifier = Modifier.height(Spacing.minTouchTarget)) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(Spacing.minTouchTarget)) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** A label, not a control: memberships are changed through the Change button. */
@Composable
private fun ReadOnlyChip(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clip(MaterialTheme.shapes.small).background(LinkSpaceTheme.colors.elevated)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
    )
}
