package app.tracksss.ui.payments

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.tracksss.R
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.ui.EntryRow
import app.tracksss.ui.Panel
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.dayName
import app.tracksss.ui.kindLabel
import app.tracksss.ui.localTime
import app.tracksss.ui.panelPadding
import app.tracksss.ui.rupees
import app.tracksss.ui.signedAmount
import app.tracksss.ui.title
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun byDay(payments: List<PaymentItem>): Map<LocalDate, List<PaymentItem>> =
    payments.groupBy { localTime(it.payment.occurredAt).toLocalDate() }

fun LazyListScope.paymentsByDay(days: Map<LocalDate, List<PaymentItem>>, onOpen: (Long) -> Unit) {
    days.forEach { (day, onDay) ->
        item(key = day.toString()) { SectionTitle(dayName(day)) }
        item(key = "payments-$day") {
            Panel(Modifier.padding(panelPadding)) {
                onDay.forEach { PaymentRow(it, onClick = { onOpen(it.id) }) }
            }
        }
    }
}

@Composable
private fun PaymentRow(item: PaymentItem, onClick: () -> Unit) {
    val time = localTime(item.payment.occurredAt).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    val detail = when {
        item.isSpending && item.kind == PaymentKind.NORMAL -> categoryLabel(item.category)
        else -> kindLabel(item.kind, item.payment.direction)
    }
    val split = when {
        item.isSplit -> stringResource(R.string.your_share, item.yourShare.rupees())
        item.paidByFriend -> stringResource(R.string.paid_by_friend)
        else -> null
    }
    val line = listOfNotNull(stringResource(R.string.time_and_detail, time, detail), split).joinToString(" · ")
    EntryRow(
        title = item.title(),
        detail = line,
        amount = item.payment.signedAmount(),
        isGain = item.payment.direction == Direction.CREDIT,
        onClick = onClick
    )
}
