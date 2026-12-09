package com.linkspace.app.feature.add

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.LsSecondaryButton
import com.linkspace.app.core.designsystem.components.lsChipColors
import com.linkspace.app.core.designsystem.components.lsFieldColors
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.feature.library.CollectionChipsPicker
import com.linkspace.app.feature.library.TagEditor

private val FILE_TYPES = arrayOf("application/pdf", "image/*")

/** Manual entry: a link, a note, or files from the system picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddItemSheet(viewModel: AddItemViewModel, onClose: () -> Unit, onViewItem: (String) -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val s = ui.state
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { viewModel.onFilesPicked(it) }

    LaunchedEffect(s.saved) {
        if (s.saved) {
            Toast.makeText(context, R.string.add_saved, Toast.LENGTH_SHORT).show()
            onClose()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = Spacing.screen)
                .verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(stringResource(R.string.add_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(AddMode.LINK to R.string.add_mode_link, AddMode.NOTE to R.string.add_mode_note, AddMode.FILE to R.string.add_mode_file).forEach { (m, label) ->
                    FilterChip(selected = s.mode == m, onClick = { viewModel.setMode(m) }, label = { Text(stringResource(label)) }, colors = lsChipColors(), enabled = !s.saving)
                }
            }

            when (s.mode) {
                AddMode.LINK -> {
                    OutlinedTextField(
                        value = s.url, onValueChange = viewModel::setUrl, enabled = !s.saving, singleLine = true,
                        label = { Text(stringResource(R.string.add_url)) },
                        isError = s.urlInvalid,
                        supportingText = if (s.urlInvalid) ({ Text(stringResource(R.string.add_url_invalid)) }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        colors = lsFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.title, onValueChange = viewModel::setTitle, enabled = !s.saving, singleLine = true,
                        label = { Text(stringResource(R.string.add_title_optional)) },
                        colors = lsFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.description, onValueChange = viewModel::setDescription, enabled = !s.saving, minLines = 2,
                        label = { Text(stringResource(R.string.add_description_optional)) },
                        colors = lsFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                }
                AddMode.NOTE -> {
                    OutlinedTextField(
                        value = s.title, onValueChange = viewModel::setTitle, enabled = !s.saving, singleLine = true,
                        label = { Text(stringResource(R.string.add_note_title)) },
                        colors = lsFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.noteContent, onValueChange = viewModel::setNote, enabled = !s.saving, minLines = 5,
                        label = { Text(stringResource(R.string.add_note_content)) },
                        colors = lsFieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                }
                AddMode.FILE -> {
                    Text(stringResource(R.string.add_file_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LsSecondaryButton(
                        text = stringResource(if (s.files.isEmpty()) R.string.add_file_choose else R.string.add_file_change),
                        onClick = { picker.launch(FILE_TYPES) },
                        icon = Icons.Outlined.AttachFile,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    s.files.forEach { Text("• ${it.displayName}", style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
                    if (s.files.size > 1) Text(stringResource(R.string.add_file_selected, s.files.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (s.skippedFiles > 0) Text(stringResource(R.string.add_file_skipped, s.skippedFiles), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (s.files.size == 1) {
                        OutlinedTextField(
                            value = s.title, onValueChange = viewModel::setTitle, enabled = !s.saving, singleLine = true,
                            label = { Text(stringResource(R.string.add_title_optional)) },
                            colors = lsFieldColors(), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Text(stringResource(R.string.share_section_save_to), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CollectionChipsPicker(
                collections = ui.collections,
                selected = s.selectedCollectionIds,
                onToggle = viewModel::toggleCollection,
                creating = s.creatingCollection,
                newName = s.newCollectionName,
                onNewName = viewModel::onNewCollectionName,
                onStartCreate = viewModel::startNewCollection,
                onCancelCreate = viewModel::cancelNewCollection,
                onSubmitCreate = viewModel::submitNewCollection,
                enabled = !s.saving,
                defaultLabel = stringResource(R.string.share_inbox),
                onClearToDefault = viewModel::clearCollections,
            )
            Text(stringResource(R.string.share_section_tags), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TagEditor(
                tags = s.tags, input = s.tagInput, suggestions = ui.tagSuggestions,
                onInput = viewModel::onTagInput, onCommit = viewModel::commitTag,
                onRemove = viewModel::removeTag, onSuggestion = viewModel::addSuggestedTag,
                enabled = !s.saving,
            )

            val duplicate = s.duplicate
            if (duplicate != null) {
                Text(stringResource(R.string.add_duplicate_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.add_duplicate_body, duplicate.title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
                    LsSecondaryButton(stringResource(R.string.add_duplicate_view), onClick = { onClose(); onViewItem(duplicate.id) }, modifier = Modifier.weight(1f))
                    LsPrimaryButton(stringResource(R.string.add_duplicate_anyway), onClick = { viewModel.save(allowDuplicate = true) }, modifier = Modifier.weight(1f))
                }
            } else {
                s.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                LsPrimaryButton(
                    text = stringResource(if (s.saving) R.string.add_saving else R.string.add_save),
                    onClick = { viewModel.save() },
                    enabled = !s.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
