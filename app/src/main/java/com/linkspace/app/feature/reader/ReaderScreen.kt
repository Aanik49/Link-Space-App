package com.linkspace.app.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.feature.detail.DetailState
import com.linkspace.app.feature.detail.ItemDetailViewModel

/** A quiet, text-only view of an item's note, with a size control. */
@Composable
fun ReaderScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: ItemDetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var size by rememberSaveable { mutableFloatStateOf(18f) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(stringResource(R.string.read_reader_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { size = (size - 2f).coerceAtLeast(14f) }, enabled = size > 14f) { Text("A−") }
            TextButton(onClick = { size = (size + 2f).coerceAtMost(30f) }, enabled = size < 30f) { Text("A+") }
        }
        val s = state
        val item = (s as? DetailState.Ready)?.detail?.library?.item
        val text = item?.note?.takeIf { it.isNotBlank() }
        if (item == null || text == null) {
            LsEmptyState(Icons.Outlined.Archive, stringResource(R.string.read_no_text), "")
        } else {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall)
                SelectionContainer {
                    Text(text, fontSize = size.sp, lineHeight = (size * 1.6f).sp, color = MaterialTheme.colorScheme.onBackground)
                }
                if (item.readStatus != ReadStatus.DONE) {
                    TextButton(onClick = { viewModel.setReadStatus(ReadStatus.DONE); onBack() }) { Text(stringResource(R.string.read_mark_done)) }
                }
            }
        }
    }
}
