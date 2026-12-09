package com.linkspace.app.feature.share

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.LsSecondaryButton
import com.linkspace.app.core.designsystem.components.lsFieldColors
import com.linkspace.app.feature.library.CollectionChipsPicker
import com.linkspace.app.feature.library.TagEditor
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.feature.library.ItemOpener
import com.linkspace.app.feature.library.iconFor
import com.linkspace.app.feature.library.labelFor
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(viewModel: ShareViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.lg),
        ) {
            when {
                state.stage == ShareStage.Saved -> SavedBlock(state.summary, onClose)
                state.draft == null && state.stage == ShareStage.Failed -> FailedBlock(state.error, onClose)
                state.draft == null -> Box(
                    Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
                else -> Form(state, viewModel, onClose)
            }
        }
    }
}

@Composable
private fun Form(state: ShareUiState, vm: ShareViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val enabled = state.stage == ShareStage.Ready || state.stage == ShareStage.Failed
    Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.share_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose, modifier = Modifier.size(Spacing.minTouchTarget)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.share_close))
            }
        }

        Preview(state, vm, enabled)

        val duplicate = state.duplicate
        if (duplicate != null) {
            DuplicateCard(
                savedOn = DateUtils.formatDateTime(context, duplicate.createdAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR),
                onOpen = { ItemOpener.open(context, duplicate); onClose() },
                onSeparate = vm::saveAsSeparateCopy,
                enabled = enabled,
            )
        }

        Section(stringResource(R.string.share_section_save_to)) { Collections(state, vm, enabled) }
        Section(stringResource(R.string.share_section_tags)) { Tags(state, vm, enabled) }

        if (state.draft !is ShareDraft.Note) {
            OutlinedTextField(
                value = state.note,
                onValueChange = vm::onNoteChange,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
                placeholder = { Text(stringResource(R.string.share_field_note_optional)) },
                minLines = 2,
                maxLines = 5,
                shape = MaterialTheme.shapes.medium,
                colors = lsFieldColors(),
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(top = Spacing.md).heightIn(min = Spacing.minTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (state.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = null,
                tint = if (state.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.share_favorite),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(start = Spacing.md),
            )
            Switch(
                checked = state.favorite,
                onCheckedChange = vm::onFavoriteChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
            )
        }

        AnimatedVisibility(state.error != null) {
            ErrorLine(state.error?.let { errorText(it) }.orEmpty())
        }
    }

    val saving = state.stage == ShareStage.Saving
    val label = when {
        saving -> stringResource(R.string.share_saving)
        state.duplicate != null -> stringResource(R.string.share_update_existing)
        else -> stringResource(R.string.share_save)
    }
    LsPrimaryButton(
        text = label,
        enabled = (state.canSave || state.stage == ShareStage.Failed) && !saving,
        onClick = {
            if (state.stage == ShareStage.Failed) vm.dismissError()
            vm.save()
        },
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
    )
}

@Composable
private fun Preview(state: ShareUiState, vm: ShareViewModel, enabled: Boolean) {
    val draft = state.draft
    val type = when (draft) {
        is ShareDraft.Link -> draft.type
        is ShareDraft.Files -> draft.files.first().type
        else -> ItemType.NOTE
    }
    Column(Modifier.fillMaxWidth().padding(top = Spacing.sm)) {
        Row(verticalAlignment = Alignment.Top) {
            Thumb(
                model = state.thumbnail ?: (draft as? ShareDraft.Files)?.files?.firstOrNull()?.takeIf { it.type == ItemType.IMAGE }?.uri,
                icon = iconFor(type),
            )
            Column(Modifier.weight(1f).padding(start = Spacing.md)) {
                if (draft is ShareDraft.Files && draft.files.size > 1) {
                    Text(
                        stringResource(R.string.share_files_count, draft.files.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                } else {
                    OutlinedTextField(
                        value = state.title,
                        onValueChange = vm::onTitleChange,
                        enabled = enabled,
                        label = { Text(stringResource(R.string.share_field_title)) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = lsFieldColors(),
                    )
                }
                Row(Modifier.padding(top = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Pill(stringResource(labelFor(type)))
                    state.domain?.let { Pill(it) }
                }
            }
        }
        if (draft is ShareDraft.Note) {
            OutlinedTextField(
                value = state.note,
                onValueChange = vm::onNoteChange,
                enabled = enabled,
                label = { Text(stringResource(R.string.share_field_note_text)) },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                shape = MaterialTheme.shapes.medium,
                colors = lsFieldColors(),
            )
        }
        state.description?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = Spacing.md),
            )
        }
        if (draft is ShareDraft.Files && draft.skipped > 0) {
            Text(
                stringResource(R.string.share_files_skipped, draft.skipped),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
        if (state.metadataLoading) {
            val loadingText = stringResource(R.string.share_fetching)
            Column(Modifier.padding(top = Spacing.md).semantics { contentDescription = loadingText }) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            }
        }
        if (state.metadataOffline) {
            Text(
                stringResource(R.string.share_offline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }
}

@Composable
private fun Thumb(model: Any?, icon: ImageVector) {
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)).background(LinkSpaceTheme.colors.elevated),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LinkSpaceTheme.colors.elevated)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    )
}

@Composable
private fun DuplicateCard(savedOn: String, onOpen: () -> Unit, onSeparate: () -> Unit, enabled: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = Spacing.lg)
            .clip(MaterialTheme.shapes.medium)
            .background(LinkSpaceTheme.colors.elevated)
            .padding(Spacing.lg),
    ) {
        Text(stringResource(R.string.share_duplicate_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.share_duplicate_body, savedOn),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )
        Row(Modifier.padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            LsSecondaryButton(text = stringResource(R.string.share_open_existing), onClick = onOpen, enabled = enabled)
            TextButton(onClick = onSeparate, enabled = enabled, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) {
                Text(stringResource(R.string.share_save_separate))
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = Spacing.lg)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(top = Spacing.sm)) { content() }
    }
}

@Composable
private fun Collections(state: ShareUiState, vm: ShareViewModel, enabled: Boolean) {
    CollectionChipsPicker(
        collections = state.collections,
        selected = state.selectedCollectionIds,
        onToggle = vm::toggleCollection,
        creating = state.creatingCollection,
        newName = state.newCollectionName,
        onNewName = vm::onNewCollectionName,
        onStartCreate = vm::startNewCollection,
        onCancelCreate = vm::cancelNewCollection,
        onSubmitCreate = vm::submitNewCollection,
        enabled = enabled,
        defaultLabel = stringResource(R.string.share_inbox),
        onClearToDefault = vm::clearCollections,
    )
}

@Composable
private fun Tags(state: ShareUiState, vm: ShareViewModel, enabled: Boolean) {
    TagEditor(
        tags = state.tags,
        input = state.tagInput,
        suggestions = state.tagSuggestions,
        onInput = vm::onTagInput,
        onCommit = vm::commitTag,
        onRemove = vm::removeTag,
        onSuggestion = vm::addSuggestedTag,
        enabled = enabled,
    )
}

@Composable
private fun SavedBlock(summary: SaveSummary?, onClose: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1_100)
        onClose()
    }
    val message = when {
        summary == null -> stringResource(R.string.share_saved_one)
        summary.updatedExisting -> stringResource(R.string.share_saved_updated)
        summary.savedCount > 1 -> stringResource(R.string.share_saved_many, summary.savedCount)
        summary.collectionNames.size == 1 -> stringResource(R.string.share_saved_collection, summary.collectionNames.first())
        summary.collectionNames.size > 1 -> stringResource(R.string.share_saved_collections, summary.collectionNames.size)
        else -> stringResource(R.string.share_saved_one)
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = LinkSpaceTheme.colors.success,
            modifier = Modifier.size(56.dp),
        )
        Text(message, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = Spacing.md))
        if (summary != null && summary.skippedCount > 0) {
            Text(
                stringResource(R.string.share_saved_skipped, summary.skippedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

@Composable
private fun FailedBlock(error: ShareError?, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
        Text(
            error?.let { errorText(it) }.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = Spacing.md),
        )
        LsSecondaryButton(text = stringResource(R.string.share_close_action), onClick = onClose)
    }
}

@Composable
private fun ErrorLine(text: String) {
    Row(Modifier.fillMaxWidth().padding(top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = Spacing.sm))
    }
}

@Composable
private fun errorText(error: ShareError): String = stringResource(
    when (error) {
        ShareError.NOTHING_TO_SAVE -> R.string.share_error_nothing
        ShareError.FILES_UNREADABLE -> R.string.share_error_files
        ShareError.SAVE_FAILED -> R.string.share_error_save
    },
)
