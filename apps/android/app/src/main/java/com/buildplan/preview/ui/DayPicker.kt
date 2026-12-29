package com.buildplan.preview.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.buildplan.preview.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** A day of the calendar. The picker speaks UTC midnights; a day here has no zone, so it is read back in UTC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(day: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, /** A third answer, beside "Anuluj". */ other: Pair<String, () -> Unit>? = null) {
    val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        modifier = Modifier.touchLens(),
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text(stringResource(R.string.costs_date_ok), color = Palette.Ink) }
        },
        dismissButton = {
            Row {
                other?.let { (word, act) -> TextButton(onClick = { act(); onDismiss() }) { Text(word, color = Palette.Error) } }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.costs_cancel), color = Palette.InkMuted) }
            }
        },
        colors = DatePickerDefaults.colors(containerColor = Palette.Sheet),
    ) {
        DatePicker(state = state, colors = DatePickerDefaults.colors(containerColor = Palette.Sheet))
    }
}
