package com.linkspace.app.feature.revisit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsErrorState
import com.linkspace.app.core.designsystem.components.LsLoadingState
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.repository.RevisitData
import com.linkspace.app.data.repository.WeeklyRecap
import com.linkspace.app.domain.model.ReminderEntry
import com.linkspace.app.feature.library.LibraryItemCard
import com.linkspace.app.feature.library.iconFor
import com.linkspace.app.feature.library.labelFor
import com.linkspace.app.feature.library.rememberDateTime

/** Items worth a second look, built only from what is in the database. */
@Composable
fun RevisitScreen(
    onOpenItem: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RevisitViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().padding(horizontal = Spacing.screen).padding(top = Spacing.lg)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.revisit_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(stringResource(R.string.revisit_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(Spacing.minTouchTarget)) {
                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.revisit_settings))
            }
        }
        Column(Modifier.padding(top = Spacing.md)) {
            when (val s = state) {
                RevisitUiState.Loading -> LsLoadingState()
                RevisitUiState.Error -> LsErrorState(onRetry = viewModel::retry)
                is RevisitUiState.Ready -> Sections(s.data, onOpenItem, onOpenSettings)
            }
        }
    }
}

@Composable
private fun Sections(data: RevisitData, onOpenItem: (String) -> Unit, onOpenSettings: () -> Unit) {
    val forgottenSubtitle = if (data.forgottenCount > 0) {
        pluralStringResource(R.plurals.revisit_forgotten_subtitle, data.forgottenCount, data.forgottenCount, data.forgottenDays)
    } else null
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.md), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Spacing.xxl)) {
        // Reminders first: they are the only section with a date the user chose.
        section(
            key = "remind",
            title = R.string.revisit_remind,
            subtitle = null,
            empty = R.string.revisit_remind_empty,
            isEmpty = data.reminders.isEmpty(),
        )
        items(data.reminders, key = { "r-" + it.reminderId }) { ReminderRow(it, onClick = { onOpenItem(it.item.id) }) }

        section("otd", R.string.revisit_on_this_day, null, R.string.revisit_on_this_day_empty, data.onThisDay.isEmpty())
        items(data.onThisDay, key = { "o-" + it.item.id }) { LibraryItemCard(it, false, false, false, { onOpenItem(it.item.id) }, null, null) }

        section(
            "forgotten", R.string.revisit_forgotten,
            forgottenSubtitle,
            R.string.revisit_forgotten_empty, data.forgotten.isEmpty(), emptyArg = data.forgottenDays,
            action = R.string.revisit_change_period to onOpenSettings,
        )
        items(data.forgotten, key = { "f-" + it.item.id }) { LibraryItemCard(it, false, false, false, { onOpenItem(it.item.id) }, null, null) }

        section("recent", R.string.revisit_recent, null, R.string.revisit_recent_empty, data.recentlyOpened.isEmpty())
        items(data.recentlyOpened, key = { "p-" + it.item.id }) { LibraryItemCard(it, false, false, false, { onOpenItem(it.item.id) }, null, null) }

        item(key = "recap-title") { SectionHeader(stringResource(R.string.revisit_recap), stringResource(R.string.revisit_recap_subtitle), null) }
        item(key = "recap") { RecapCard(data.recap) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    key: String,
    title: Int,
    subtitle: String?,
    empty: Int,
    isEmpty: Boolean,
    emptyArg: Int? = null,
    action: Pair<Int, () -> Unit>? = null,
) {
    item(key = "h-$key") { SectionHeader(stringResource(title), subtitle, action) }
    if (isEmpty) {
        item(key = "e-$key") {
            Text(
                if (emptyArg != null) stringResource(empty, emptyArg) else stringResource(empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String?, action: Pair<Int, () -> Unit>?) {
    Row(Modifier.fillMaxWidth().padding(top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) {
            androidx.compose.material3.TextButton(onClick = action.second, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) { Text(stringResource(action.first)) }
        }
    }
}

@Composable
private fun ReminderRow(entry: ReminderEntry, onClick: () -> Unit) {
    val overdue = entry.remindAt <= nowMillis()
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(iconFor(entry.item.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(entry.item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(if (overdue) R.string.revisit_reminder_overdue else R.string.revisit_reminder_due, rememberDateTime(entry.remindAt)),
                style = MaterialTheme.typography.bodySmall,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecapCard(recap: WeeklyRecap) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (recap.isEmpty) {
            Text(stringResource(R.string.revisit_recap_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
            Stat(recap.saved, stringResource(R.string.revisit_recap_saved))
            Stat(recap.opened, stringResource(R.string.revisit_recap_opened))
        }
        if (recap.collections.isNotEmpty()) {
            Text(stringResource(R.string.revisit_recap_collections), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            recap.collections.forEach {
                Text("${it.name} · " + pluralStringResource(R.plurals.revisit_recap_items, it.count, it.count), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (recap.types.isNotEmpty()) {
            Text(stringResource(R.string.revisit_recap_types), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                recap.types.forEach { AssistChip(onClick = {}, enabled = false, label = { Text("${stringResource(labelFor(it.type))} ${it.count}") }) }
            }
        }
    }
}

@Composable
private fun Stat(value: Int, label: String) {
    Column {
        Text(value.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
