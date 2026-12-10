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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.linkspace.app.core.designsystem.components.LsCard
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
import com.linkspace.app.core.designsystem.theme.AccentAmber
import com.linkspace.app.core.designsystem.theme.AccentBlue
import com.linkspace.app.core.designsystem.theme.AccentViolet
import com.linkspace.app.core.designsystem.theme.Coral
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
                is RevisitUiState.Ready -> Sections(s.data, onOpenItem, onOpenSettings, onDone = viewModel::markDone)
            }
        }
    }
}

@Composable
private fun Sections(data: RevisitData, onOpenItem: (String) -> Unit, onOpenSettings: () -> Unit, onDone: (String) -> Unit) {
    val forgottenSubtitle = if (data.forgottenCount > 0) {
        pluralStringResource(R.plurals.revisit_forgotten_subtitle, data.forgottenCount, data.forgottenCount, data.forgottenDays)
    } else null
    val upNextSubtitle = if (data.upNextCount > data.upNext.size) stringResource(R.string.read_up_next_more, data.upNextCount - data.upNext.size) else stringResource(R.string.read_up_next_hint)
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.md), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Spacing.xxl)) {
        // Up next: the user's own reading list.
        section(
            "upnext", Icons.AutoMirrored.Outlined.MenuBook, R.string.read_up_next,
            upNextSubtitle,
            data.upNextCount, R.string.read_up_next_empty, data.upNext.isEmpty(),
        )
        items(data.upNext, key = { "u-" + it.item.id }) { entry ->
            Column {
                LibraryItemCard(entry, false, false, false, { onOpenItem(entry.item.id) }, null, null)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    androidx.compose.material3.TextButton(onClick = { onDone(entry.item.id) }) { Text(stringResource(R.string.read_mark_done)) }
                }
            }
        }

        // Reminders next: they are the only section with a date the user chose.
        section("remind", Icons.Outlined.NotificationsActive, R.string.revisit_remind, null, data.reminders.size, R.string.revisit_remind_empty, data.reminders.isEmpty())
        items(data.reminders, key = { "r-" + it.reminderId }) { ReminderRow(it, onClick = { onOpenItem(it.item.id) }) }

        section("otd", Icons.Outlined.Event, R.string.revisit_on_this_day, null, data.onThisDay.size, R.string.revisit_on_this_day_empty, data.onThisDay.isEmpty())
        items(data.onThisDay, key = { "o-" + it.item.id }) { LibraryItemCard(it, false, false, false, { onOpenItem(it.item.id) }, null, null) }

        section(
            "forgotten", Icons.Outlined.Inventory2, R.string.revisit_forgotten, forgottenSubtitle, data.forgottenCount,
            R.string.revisit_forgotten_empty, data.forgotten.isEmpty(), emptyArg = data.forgottenDays,
            action = R.string.revisit_change_period to onOpenSettings,
        )
        items(data.forgotten, key = { "f-" + it.item.id }) { LibraryItemCard(it, false, false, false, { onOpenItem(it.item.id) }, null, null) }

        section("recent", Icons.Outlined.History, R.string.revisit_recent, null, data.recentlyOpened.size, R.string.revisit_recent_empty, data.recentlyOpened.isEmpty())
        items(data.recentlyOpened, key = { "p-" + it.item.id }) { LibraryItemCard(it, false, false, false, { onOpenItem(it.item.id) }, null, null) }

        item(key = "recap-title") { SectionHeader(Icons.Outlined.Insights, stringResource(R.string.revisit_recap), stringResource(R.string.revisit_recap_subtitle), 0, null) }
        item(key = "recap") { RecapCard(data.recap) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    key: String,
    icon: ImageVector,
    title: Int,
    subtitle: String?,
    count: Int,
    empty: Int,
    isEmpty: Boolean,
    emptyArg: Int? = null,
    action: Pair<Int, () -> Unit>? = null,
) {
    item(key = "h-$key") { SectionHeader(icon, stringResource(title), subtitle, count, action, tintFor(key)) }
    if (isEmpty) {
        item(key = "e-$key") { EmptyCard(icon, if (emptyArg != null) stringResource(empty, emptyArg) else stringResource(empty)) }
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String, subtitle: String?, count: Int, action: Pair<Int, () -> Unit>?, tint: Color = MaterialTheme.colorScheme.primary) {
    Row(Modifier.fillMaxWidth().padding(top = Spacing.lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        IconBubble(icon, size = 36.dp, tint = tint)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.semantics { heading() })
                if (count > 0) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)) {
                        Text(count.toString(), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) {
            androidx.compose.material3.TextButton(onClick = action.second, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) { Text(stringResource(action.first)) }
        }
    }
}

@Composable
private fun tintFor(key: String): Color = when (key) {
    "remind" -> AccentAmber
    "otd" -> AccentViolet
    "forgotten" -> Coral
    "upnext" -> AccentBlue
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun IconBubble(icon: ImageVector, size: androidx.compose.ui.unit.Dp, tint: Color = MaterialTheme.colorScheme.primary) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

/** Calm placeholder for a section with nothing in it yet. */
@Composable
private fun EmptyCard(icon: ImageVector, text: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = LinkSpaceTheme.colors.elevated.copy(alpha = 0.55f)) {
        Row(Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(24.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReminderRow(entry: ReminderEntry, onClick: () -> Unit) {
    val overdue = entry.remindAt <= nowMillis()
    val tint = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    LsCard(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            IconBubble(iconFor(entry.item.type), size = 44.dp, tint = tint)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                Surface(shape = CircleShape, color = tint.copy(alpha = 0.14f)) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                        Text(
                            stringResource(if (overdue) R.string.revisit_reminder_overdue else R.string.revisit_reminder_due, rememberDateTime(entry.remindAt)),
                            style = MaterialTheme.typography.labelMedium, color = tint,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecapCard(recap: WeeklyRecap) {
    if (recap.isEmpty) {
        EmptyCard(Icons.Outlined.Insights, stringResource(R.string.revisit_recap_empty))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            StatTile(Icons.Outlined.AddCircleOutline, recap.saved, stringResource(R.string.revisit_recap_saved), Modifier.weight(1f))
            StatTile(Icons.AutoMirrored.Outlined.OpenInNew, recap.opened, stringResource(R.string.revisit_recap_opened), Modifier.weight(1f))
        }
        if (recap.collections.isNotEmpty()) {
            LsCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.revisit_recap_collections), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                val top = recap.collections.maxOf { it.count }.coerceAtLeast(1)
                Column(Modifier.padding(top = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    recap.collections.forEach {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text(it.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(pluralStringResource(R.plurals.revisit_recap_items, it.count, it.count), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(
                                progress = { it.count.toFloat() / top },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                drawStopIndicator = {},
                            )
                        }
                    }
                }
            }
        }
        if (recap.types.isNotEmpty()) {
            LsCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.revisit_recap_types), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                FlowRow(Modifier.padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    recap.types.forEach {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(iconFor(it.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text("${stringResource(labelFor(it.type))}  ${it.count}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(icon: ImageVector, value: Int, label: String, modifier: Modifier = Modifier) {
    LsCard(modifier) {
        IconBubble(icon, size = 36.dp)
        Text(value.toString(), Modifier.padding(top = Spacing.md), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
