package app.tracksss.ui

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.tracksss.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The current time for today, and noon for any other day. */
fun timeOn(day: LocalDate): Long {
    val time = if (day == LocalDate.now()) LocalTime.now() else LocalTime.NOON
    return day.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

/** The date picker works in UTC, so days are converted at UTC midnight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayDialog(day: LocalDate, allowed: (LocalDate) -> Boolean, onClose: () -> Unit, onChoose: (LocalDate) -> Unit) {
    fun toDay(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = allowed(toDay(utcTimeMillis))
        }
    )
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onChoose(toDay(it)) } }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    ) { DatePicker(state) }
}
