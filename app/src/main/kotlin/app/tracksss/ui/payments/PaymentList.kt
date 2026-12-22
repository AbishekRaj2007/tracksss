package app.tracksss.ui.payments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.dayName
import app.tracksss.ui.kindLabel
import app.tracksss.ui.localTime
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
        items(onDay, key = { it.id }) { PaymentRow(it, onClick = { onOpen(it.id) }) }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)
            .semantics { heading() }
    )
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
    ListItem(
        supportingContent = { Text(line) },
        trailingContent = { Text(item.payment.signedAmount(), style = MaterialTheme.typography.bodyLarge) },
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(item.title(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
