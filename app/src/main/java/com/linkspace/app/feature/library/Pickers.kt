package com.linkspace.app.feature.library

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.lsChipColors
import com.linkspace.app.core.designsystem.components.lsFieldColors
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.domain.model.CollectionSummary

/** Collection chips with an inline "New" field. Used by the save sheet, add sheet and pickers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionChipsPicker(
    collections: List<CollectionSummary>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    creating: Boolean,
    newName: String,
    onNewName: (String) -> Unit,
    onStartCreate: () -> Unit,
    onCancelCreate: () -> Unit,
    onSubmitCreate: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    defaultLabel: String? = null,
    onClearToDefault: (() -> Unit)? = null,
) {
    Column(modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (defaultLabel != null && onClearToDefault != null) {
                FilterChip(
                    selected = selected.isEmpty(),
                    onClick = onClearToDefault,
                    enabled = enabled,
                    label = { Text(defaultLabel) },
                    colors = lsChipColors(),
                )
            }
            collections.forEach { c ->
                FilterChip(
                    selected = c.id in selected,
                    onClick = { onToggle(c.id) },
                    enabled = enabled,
                    label = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = lsChipColors(),
                )
            }
            if (!creating) {
                AssistChip(
                    onClick = onStartCreate,
                    enabled = enabled,
                    label = { Text(stringResource(R.string.share_new_collection)) },
                    leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
        if (creating) {
            Row(Modifier.fillMaxWidth().padding(top = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = onNewName,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.share_new_collection_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmitCreate() }),
                    shape = MaterialTheme.shapes.medium,
                    colors = lsFieldColors(),
                )
                TextButton(onClick = onSubmitCreate, enabled = newName.isNotBlank(), modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) {
                    Text(stringResource(R.string.share_new_collection_add))
                }
                TextButton(onClick = onCancelCreate, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) {
                    Text(stringResource(R.string.share_new_collection_cancel))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagEditor(
    tags: List<String>,
    input: String,
    suggestions: List<String>,
    onInput: (String) -> Unit,
    onCommit: () -> Unit,
    onRemove: (String) -> Unit,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(modifier) {
        if (tags.isNotEmpty()) {
            FlowRow(Modifier.padding(bottom = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                tags.forEach { tag ->
                    InputChip(
                        selected = true,
                        onClick = { onRemove(tag) },
                        enabled = enabled,
                        label = { Text("#$tag") },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.share_tag_remove, tag), modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.share_tag_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onCommit() }),
            shape = MaterialTheme.shapes.medium,
            colors = lsFieldColors(),
        )
        if (suggestions.isNotEmpty()) {
            FlowRow(Modifier.padding(top = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                suggestions.forEach { tag ->
                    SuggestionChip(onClick = { onSuggestion(tag) }, enabled = enabled, label = { Text("#$tag") })
                }
            }
        }
    }
}

/** Pure tag-list rules shared by sheets: add, de-duplicate ignoring case, respect limits. */
internal fun addTagTo(tags: List<String>, raw: String): List<String> {
    val tag = SaveRepository.cleanTag(raw) ?: return tags
    return if (tags.any { it.equals(tag, true) } || tags.size >= SaveRepository.MAX_TAGS) tags else tags + tag
}

internal fun tagSuggestions(all: List<String>, chosen: List<String>, input: String): List<String> {
    val q = input.trim().trimStart('#').lowercase()
    return all.filter { t -> chosen.none { it.equals(t, true) } && (q.isEmpty() || t.lowercase().contains(q)) }.take(8)
}

/**
 * Sheet to choose collections.
 * @param initialSelected current memberships (details screen) or empty (adding many items)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionPickerSheet(
    title: String,
    collections: List<CollectionSummary>,
    initialSelected: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onCreateCollection: (name: String, onCreated: (String) -> Unit) -> Unit,
) {
    var selected by remember { mutableStateOf(initialSelected) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = Spacing.screen).padding(bottom = Spacing.lg)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (collections.isEmpty()) {
                Text(
                    stringResource(R.string.no_collections_to_pick),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = Spacing.md)) {
                CollectionChipsPicker(
                    collections = collections,
                    selected = selected,
                    onToggle = { id -> selected = if (id in selected) selected - id else selected + id },
                    creating = creating,
                    newName = newName,
                    onNewName = { newName = it.take(SaveRepository.MAX_NAME) },
                    onStartCreate = { creating = true },
                    onCancelCreate = { creating = false; newName = "" },
                    onSubmitCreate = {
                        onCreateCollection(newName) { id ->
                            selected = selected + id
                            creating = false
                            newName = ""
                        }
                    },
                )
            }
            LsPrimaryButton(
                text = stringResource(R.string.apply),
                onClick = { onConfirm(selected) },
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
            )
        }
    }
}

/**
 * Sheet to edit tags. [currentTags] is what the target item(s) have now.
 * The result lists tags to add and tags to remove, so it works for one item or a whole selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagSheet(
    currentTags: List<String>,
    allTags: List<String>,
    onConfirm: (add: List<String>, remove: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var tags by remember { mutableStateOf(currentTags) }
    var input by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = Spacing.screen).padding(bottom = Spacing.lg)) {
            Text(stringResource(R.string.manage_tags_title), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = Spacing.md)) {
                TagEditor(
                    tags = tags,
                    input = input,
                    suggestions = tagSuggestions(allTags, tags, input),
                    onInput = {
                        if (it.endsWith(',') || it.endsWith('\n')) {
                            tags = addTagTo(tags, it.dropLast(1)); input = ""
                        } else input = it.take(SaveRepository.MAX_TAG_LENGTH)
                    },
                    onCommit = { tags = addTagTo(tags, input); input = "" },
                    onRemove = { tag -> tags = tags - tag },
                    onSuggestion = { tags = addTagTo(tags, it) },
                )
            }
            LsPrimaryButton(
                text = stringResource(R.string.apply),
                onClick = {
                    // A tag typed but not confirmed still counts.
                    val final = addTagTo(tags, input)
                    val add = final.filter { t -> currentTags.none { it.equals(t, true) } }
                    val remove = currentTags.filter { t -> final.none { it.equals(t, true) } }
                    onConfirm(add, remove)
                },
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
            )
        }
    }
}

@Composable
fun ConfirmDeleteDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_items_title)) },
        text = {
            Text(
                if (count == 1) stringResource(R.string.delete_one_body) else stringResource(R.string.delete_many_body, count),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) {
                Text(stringResource(R.string.delete_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) { Text(stringResource(R.string.cancel)) }
        },
    )
}
