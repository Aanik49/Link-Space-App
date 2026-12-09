package com.linkspace.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsCard
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.model.UserPreferences
import com.linkspace.app.feature.reminder.openNotificationSettings
import com.linkspace.app.feature.reminder.rememberNotificationPermissionRequester
import com.linkspace.app.feature.reminder.rememberNotificationsAllowed
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private enum class TimeTarget { Preferred, QuietStart, QuietEnd }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenData: () -> Unit, onOpenPrivacy: () -> Unit, modifier: Modifier = Modifier, viewModel: SettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val allowed by rememberNotificationsAllowed()
    var picking by remember { mutableStateOf<TimeTarget?>(null) }
    // The switch is only turned on after Android confirms; a refusal leaves it off.
    val askPermission = rememberNotificationPermissionRequester { granted -> if (granted) viewModel.setNotificationsEnabled(true) }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(Spacing.minTouchTarget)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            LsCard {
                NavRow(stringResource(R.string.data_title), stringResource(R.string.data_entry_body), onOpenData)
                NavRow(stringResource(R.string.data_privacy_policy), stringResource(R.string.data_privacy_policy_body), onOpenPrivacy)
            }

            LsCard {
                SwitchRow(
                    title = stringResource(R.string.settings_notifications),
                    body = stringResource(R.string.settings_notifications_body),
                    checked = prefs.notificationsEnabled && allowed,
                    onChange = { on ->
                        if (!on) viewModel.setNotificationsEnabled(false)
                        else if (allowed) viewModel.setNotificationsEnabled(true)
                        else askPermission()
                    },
                )
                if (!allowed) {
                    Text(stringResource(R.string.settings_blocked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { openNotificationSettings(context) }) { Text(stringResource(R.string.settings_open_system)) }
                }
                Text(stringResource(R.string.settings_timing_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            LsCard {
                Text(stringResource(R.string.settings_forgotten), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_forgotten_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    UserPreferences.FORGOTTEN_DAY_OPTIONS.forEach { days ->
                        FilterChip(
                            selected = prefs.forgottenDays == days,
                            onClick = { viewModel.setForgottenDays(days) },
                            label = { Text(pluralStringResource(R.plurals.settings_days, days, days)) },
                        )
                    }
                }
            }

            LsCard {
                SwitchRow(stringResource(R.string.settings_daily), stringResource(R.string.settings_daily_body), prefs.dailyNudge, viewModel::setDailyNudge)
                SwitchRow(stringResource(R.string.settings_weekly), stringResource(R.string.settings_weekly_body), prefs.weeklyRecap, viewModel::setWeeklyRecap)
            }

            LsCard {
                TimeRow(stringResource(R.string.settings_time), stringResource(R.string.settings_time_body), prefs.reminderMinute) { picking = TimeTarget.Preferred }
            }

            LsCard {
                SwitchRow(
                    stringResource(R.string.settings_quiet), stringResource(R.string.settings_quiet_body), prefs.quietHoursEnabled,
                ) { viewModel.setQuietHours(it, prefs.quietStartMinute, prefs.quietEndMinute) }
                if (prefs.quietHoursEnabled) {
                    TimeRow(stringResource(R.string.settings_quiet_from), null, prefs.quietStartMinute) { picking = TimeTarget.QuietStart }
                    TimeRow(stringResource(R.string.settings_quiet_to), null, prefs.quietEndMinute) { picking = TimeTarget.QuietEnd }
                }
            }
        }
    }

    picking?.let { target ->
        val initial = when (target) {
            TimeTarget.Preferred -> prefs.reminderMinute
            TimeTarget.QuietStart -> prefs.quietStartMinute
            TimeTarget.QuietEnd -> prefs.quietEndMinute
        }
        TimeDialog(initial, onDismiss = { picking = null }) { minute ->
            when (target) {
                TimeTarget.Preferred -> viewModel.setReminderMinute(minute)
                TimeTarget.QuietStart -> viewModel.setQuietHours(true, minute, prefs.quietEndMinute)
                TimeTarget.QuietEnd -> viewModel.setQuietHours(true, prefs.quietStartMinute, minute)
            }
            picking = null
        }
    }
}

@Composable
private fun NavRow(title: String, body: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = Spacing.minTouchTarget), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TimeRow(title: String, body: String?, minute: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onClick) { Text(formatMinute(minute)) }
    }
}

private fun formatMinute(minute: Int): String =
    LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initialMinute: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(initialMinute / 60, initialMinute % 60, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.common_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
