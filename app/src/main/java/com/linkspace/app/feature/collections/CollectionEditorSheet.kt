package com.linkspace.app.feature.collections

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.LsSecondaryButton
import com.linkspace.app.core.designsystem.components.lsFieldColors
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.domain.model.CollectionSummary
import java.io.File

/**
 * Create or edit a collection: name, description, icon, colour and cover image.
 * @param initial the collection being edited, or null to create one
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CollectionEditorSheet(
    initial: CollectionSummary?,
    onSave: (CollectionDraft, onResult: (CollectionResult) -> Unit) -> Unit,
    onImportCover: (Uri, onResult: (String?) -> Unit) -> Unit,
    onDiscardCover: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var icon by remember { mutableStateOf(initial?.iconName ?: CollectionStyle.DEFAULT_ICON) }
    var color by remember { mutableStateOf(initial?.colorHex) }
    var cover by remember { mutableStateOf(initial?.coverPath) }
    var error by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }

    // A cover picked but never saved must not be left behind in app storage.
    fun discardUnsavedCover() {
        cover?.takeIf { it != initial?.coverPath }?.let(onDiscardCover)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onImportCover(uri) { path ->
                if (path == null) error = R.string.collection_cover_failed else {
                    discardUnsavedCover()
                    cover = path
                    error = null
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { discardUnsavedCover(); onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = Spacing.screen).padding(bottom = Spacing.lg)) {
            Text(
                stringResource(if (initial == null) R.string.collection_new else R.string.collection_edit),
                style = MaterialTheme.typography.titleLarge,
            )
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(top = Spacing.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(SaveRepository.MAX_NAME); error = null },
                    label = { Text(stringResource(R.string.collection_name)) },
                    singleLine = true,
                    isError = error == R.string.collection_name_taken || error == R.string.collection_name_invalid,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = lsFieldColors(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(200) },
                    label = { Text(stringResource(R.string.collection_description)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                    shape = MaterialTheme.shapes.medium,
                    colors = lsFieldColors(),
                )

                Label(stringResource(R.string.collection_icon))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    CollectionStyle.icons.forEach { (key, vector) ->
                        val chosen = key == icon
                        Surface(
                            onClick = { icon = key },
                            shape = CircleShape,
                            color = if (chosen) LinkSpaceTheme.colors.elevated else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else LinkSpaceTheme.colors.border),
                            modifier = Modifier.size(Spacing.minTouchTarget).semantics { contentDescription = key },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(vector, contentDescription = null, tint = CollectionStyle.color(color) ?: MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                Label(stringResource(R.string.collection_color))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    CollectionStyle.colors.forEach { hex ->
                        val chosen = hex.equals(color, ignoreCase = true)
                        val swatch = CollectionStyle.color(hex) ?: MaterialTheme.colorScheme.primary
                        Box(
                            Modifier
                                .size(Spacing.minTouchTarget)
                                .clip(CircleShape)
                                .clickable { color = if (chosen) null else hex }
                                .semantics { contentDescription = hex },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(swatch), contentAlignment = Alignment.Center) {
                                if (chosen) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.Black.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Label(stringResource(R.string.collection_cover))
                if (cover != null) {
                    AsyncImage(
                        model = File(context.filesDir, cover!!),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(140.dp).clip(MaterialTheme.shapes.medium),
                    )
                }
                Row(Modifier.padding(top = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    LsSecondaryButton(
                        text = stringResource(if (cover == null) R.string.collection_cover_choose else R.string.collection_cover_change),
                        onClick = { picker.launch(arrayOf("image/*")) },
                    )
                    if (cover != null) {
                        TextButton(
                            onClick = { discardUnsavedCover(); cover = null },
                            modifier = Modifier.heightIn(min = Spacing.minTouchTarget),
                        ) { Text(stringResource(R.string.collection_cover_remove)) }
                    }
                }
            }
            error?.let {
                Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = Spacing.sm))
            }
            LsPrimaryButton(
                text = stringResource(R.string.save),
                enabled = name.isNotBlank() && !saving,
                onClick = {
                    saving = true
                    onSave(CollectionDraft(name, description, icon, color, cover)) { result ->
                        saving = false
                        when (result) {
                            is CollectionResult.Saved -> onDismiss()
                            CollectionResult.NameTaken -> error = R.string.collection_name_taken
                            CollectionResult.InvalidName -> error = R.string.collection_name_invalid
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.lg, bottom = Spacing.sm),
    )
}
