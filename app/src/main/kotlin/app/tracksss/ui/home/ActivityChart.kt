package app.tracksss.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.tracksss.R
import app.tracksss.core.ledger.Totals
import app.tracksss.core.ledger.totalsOf
import app.tracksss.data.PaymentItem
import app.tracksss.ui.LedgerColors
import app.tracksss.ui.localTime
import app.tracksss.ui.rupees
import java.time.LocalDate
import java.time.YearMonth

internal enum class Period(val label: Int) {
    DAY(R.string.range_day),
    WEEK(R.string.range_week),
    MONTH(R.string.range_month),
    QUARTER(R.string.range_quarter),
    YEAR(R.string.range_year),
    ALL(R.string.range_all)
}

internal data class ActivitySeries(val payments: List<PaymentItem>, val total: Totals, val points: List<Totals>)

/** Ranges end today or on the last day of the selected historical month. Keep empty intervals in the line. */
internal fun activitySeries(
    payments: List<PaymentItem>,
    month: YearMonth,
    period: Period,
    today: LocalDate
): ActivitySeries {
    val end = minOf(today, month.atEndOfMonth())
    val start = when (period) {
        Period.DAY -> end
        Period.WEEK -> end.minusDays(6)
        Period.MONTH -> month.atDay(1)
        Period.QUARTER -> month.minusMonths(2).atDay(1)
        Period.YEAR -> month.minusMonths(11).atDay(1)
        Period.ALL -> payments.lastOrNull()?.let { localTime(it.payment.occurredAt).toLocalDate() } ?: end
    }
    val days = (end.toEpochDay() - start.toEpochDay() + 1).coerceAtLeast(1)
    val count = when (period) {
        Period.DAY -> 24
        Period.MONTH -> minOf(days, 15).toInt()
        Period.QUARTER -> 13
        Period.YEAR -> 12
        else -> minOf(days, 36).toInt()
    }
    val groups = List(count) { mutableListOf<PaymentItem>() }
    val visible = payments.filter { item ->
        val time = localTime(item.payment.occurredAt)
        val date = time.toLocalDate()
        if (date !in start..end) return@filter false
        val index = when (period) {
            Period.DAY -> time.hour
            Period.YEAR -> (time.year - start.year) * 12 + time.monthValue - start.monthValue
            else -> ((date.toEpochDay() - start.toEpochDay()) * count / days).toInt()
        }
        groups[index].add(item)
        true
    }
    fun totals(items: List<PaymentItem>) = totalsOf(items.map { it.toLedgerItem() })
    return ActivitySeries(visible, totals(visible), groups.map(::totals))
}

internal val headerBrush = Brush.horizontalGradient(listOf(LedgerColors.dusk, LedgerColors.violet))

@Composable
internal fun ActivityChart(
    series: ActivitySeries,
    period: Period,
    onPeriod: (Period) -> Unit,
    monthPicker: @Composable () -> Unit
) {
    var income by rememberSaveable { mutableStateOf(false) }
    fun value(totals: Totals) = if (income) totals.received else totals.spent
    val colors = MaterialTheme.colorScheme
    val amount = value(series.total).rupees()
    Column(
        Modifier.fillMaxWidth().background(headerBrush).background(
            Brush.verticalGradient(0f to Color.Transparent, 0.36f to Color.Transparent, 1f to colors.background)
        )
    ) {
        FlowRow(Modifier.fillMaxWidth().padding(start = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false, true).forEach { incoming ->
                    val selected = income == incoming
                    val label = if (incoming) R.string.received else R.string.spent
                    Box(
                        Modifier.sizeIn(minHeight = 48.dp).selectable(selected, role = Role.Tab) { income = incoming },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.background(
                                if (selected) LedgerColors.selected else Color.White.copy(alpha = 0.07f),
                                MaterialTheme.shapes.small
                            ).padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            monthPicker()
        }
        Text(
            buildAnnotatedString {
                append(amount)
                val dot = amount.indexOf('.')
                if (dot >= 0) addStyle(SpanStyle(fontSize = 0.62.em), dot, amount.length)
            },
            style = MaterialTheme.typography.displaySmall,
            fontSize = if (amount.length > 12) 30.sp else 42.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)
        )
        ActivityLine(series.points.map { value(it).paise })
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp).selectableGroup(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Period.entries.forEach { option ->
            val selected = option == period
            Box(
                Modifier.weight(1f).height(48.dp).clip(MaterialTheme.shapes.small)
                    .background(if (selected) colors.surfaceVariant else Color.Transparent)
                    .selectable(selected, role = Role.Tab) { onPeriod(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(option.label),
                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun ActivityLine(values: List<Long>) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(112.dp)) {
        val low = minOf(0L, values.min()).toDouble()
        val high = maxOf(0L, values.max()).toDouble()
        val step = size.width / values.lastIndex.coerceAtLeast(1)
        fun y(value: Long) = size.height * (0.91f - 0.82f * ((value - low) / (high - low).coerceAtLeast(1.0)).toFloat())
        val line = Path()
        var last = y(values.first())
        line.moveTo(0f, last)
        if (values.size == 1) line.lineTo(size.width, last)
        // Horizontal tangents keep the curve inside each pair of actual values.
        for (i in 1..values.lastIndex) {
            val next = y(values[i])
            line.cubicTo((i - 0.62f) * step, last, (i - 0.38f) * step, next, step * i, next)
            last = next
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, colors.background)
        drawPath(line, colors.primary, style = Stroke(2.dp.toPx()))
    }
}
