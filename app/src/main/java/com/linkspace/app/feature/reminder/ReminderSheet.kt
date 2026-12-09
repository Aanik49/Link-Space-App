package com.linkspace.app.feature.reminder

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.domain.revisit.ReminderPreset
import com.linkspace.app.domain.revisit.ReminderTimes
import com.linkspace.app.feature.library.rememberDateTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Presets show the exact day they land on. Custom opens a date, then a time picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSheet(reminderMinute: Int, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { nowMillis() }
    var custom by remember { mutableStateOf(false) }

    if (custom) {
        CustomReminder(now, zone, reminderMinute, onPick = onPick, onDismiss = { custom = false })
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl)) {
            Text(stringResource(R.string.reminder_title), style = MaterialTheme.typography.titleLarge)
            val presets = listOf(
                ReminderPreset.TOMORROW to R.string.reminder_tomorrow,
                ReminderPreset.IN_3_DAYS to R.string.reminder_in_3_days,
                ReminderPreset.IN_7_DAYS to R.string.reminder_in_7_days,
            )
            presets.forEach { (preset, label) ->
                val at = ReminderTimes.preset(preset, now, zone, reminderMinute)
                OptionRow(stringResource(label), rememberDateTime(at)) { onPick(at) }
            }
            OptionRow(stringResource(R.string.reminder_custom), null) { custom = true }
        }
    }
}

@Composable
private fun OptionRow(title: String, detail: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomReminder(now: Long, zone: ZoneId, defaultMinute: Int, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var past by remember { mutableStateOf(false) }

    if (date == null) {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // The picker works in UTC days, so today starts at UTC midnight of the local date.
        val todayUtc = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = todayUtc + 24L * 60 * 60 * 1000,
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                }) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
        ) { DatePicker(state) }
    } else {
        val picked = date!!
        val time = rememberTimePickerState(defaultMinute / 60, defaultMinute % 60, is24Hour = false)
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.reminder_pick_time)) },
            text = {
                Column {
                    TimePicker(time)
                    if (past) Text(stringResource(R.string.reminder_past), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val at = picked.atTime(LocalTime.of(time.hour, time.minute)).atZone(zone).toInstant().toEpochMilli()
                    if (at <= nowMillis()) past = true else onPick(at)
                }) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}
