package com.linkspace.app.feature.duplicates

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.repository.DuplicateGroup
import com.linkspace.app.feature.data.SubScreenBar

@Composable
fun DuplicatesScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: DuplicatesViewModel = hiltViewModel()) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    // Which item to keep per link. Until the user picks, the oldest one (first row) is kept.
    val picks = remember { mutableStateMapOf<String, String>() }
    Column(modifier.fillMaxSize()) {
        SubScreenBar(stringResource(R.string.dup_title), onBack)
        val list = groups
        when {
            list == null -> Unit
            list.isEmpty() -> LsEmptyState(Icons.Outlined.ContentCopy, stringResource(R.string.dup_empty_title), stringResource(R.string.dup_empty_body))
            else -> LazyColumn(
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "intro") {
                    Text(stringResource(R.string.dup_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(list, key = { it.key }) { group ->
                    val keep = picks[group.key]?.takeIf { id -> group.items.any { it.id == id } } ?: group.items.first().id
                    GroupCard(group, keep, onPick = { picks[group.key] = it }, onMerge = { viewModel.merge(group, keep) })
                }
            }
        }
    }
}

@Composable
private fun GroupCard(group: DuplicateGroup, keep: String, onPick: (String) -> Unit, onMerge: () -> Unit) {
    LsCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.md)) {
        Text(group.items.first().domain ?: group.key, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(stringResource(R.string.dup_keep_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Spacing.xs))
        group.items.forEach { item ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = Spacing.minTouchTarget).selectable(item.id == keep, role = Role.RadioButton) { onPick(item.id) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = item.id == keep, onClick = null)
                Column(Modifier.padding(start = Spacing.md)) {
                    Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    val saved = DateUtils.getRelativeTimeSpanString(item.createdAt, nowMillis(), DateUtils.DAY_IN_MILLIS).toString()
                    val extras = buildList {
                        add(stringResource(R.string.dup_saved, saved))
                        if (item.isFavorite) add(stringResource(R.string.dup_favorite))
                        if (item.isArchived) add(stringResource(R.string.dup_archived))
                    }
                    Text(extras.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Button(onClick = onMerge, modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm).heightIn(min = Spacing.minTouchTarget)) {
            Text(pluralStringResource(R.plurals.dup_merge, group.items.size - 1, group.items.size - 1))
        }
    }
}
