package app.tracksss.ui.payments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.ui.EntryGroup
import app.tracksss.ui.EntryRow
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.amountColor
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
        item(key = "payments-$day") {
            EntryGroup(onDay) { item -> PaymentRow(item, onClick = { onOpen(item.id) }) }
        }
    }
}

private fun PaymentItem.symbol(): Pair<Int, Color> = when {
    kind == PaymentKind.SELF_TRANSFER || kind == PaymentKind.REPAYMENT || kind == PaymentKind.CARD_BILL ->
        R.drawable.ic_transfer to Color(0xFF97B5D5)

    payment.direction == Direction.CREDIT -> R.drawable.ic_incoming to Color(0xFF81C6AB)

    else -> when (category) {
        BuiltInCategory.FOOD -> R.drawable.ic_meal to Color(0xFFDAA375)
        BuiltInCategory.GROCERIES -> R.drawable.ic_basket to Color(0xFF83C3AF)
        BuiltInCategory.TRAVEL -> R.drawable.ic_travel to Color(0xFF83BDCE)
        BuiltInCategory.SHOPPING -> R.drawable.ic_bag to Color(0xFFBA9DDB)
        BuiltInCategory.BILLS, BuiltInCategory.FEES -> R.drawable.ic_bill to Color(0xFFD7B978)
        BuiltInCategory.RENT -> R.drawable.ic_home to Color(0xFFAEABE1)
        BuiltInCategory.HEALTH -> R.drawable.ic_health to Color(0xFFD49A9F)
        BuiltInCategory.EDUCATION -> R.drawable.ic_education to Color(0xFF99B7DD)
        BuiltInCategory.ENTERTAINMENT -> R.drawable.ic_play to Color(0xFFD69CBC)
        BuiltInCategory.CASH -> R.drawable.ic_cash to Color(0xFF93B892)
        else -> R.drawable.ic_outgoing to Color(0xFFD79485)
    }
}

@Composable
private fun PaymentIcon(item: PaymentItem) {
    val (icon, tint) = item.symbol()
    val fill = Brush.linearGradient(listOf(tint.copy(alpha = 0.46f), tint.copy(alpha = 0.18f)))
    Box(Modifier.size(42.dp).background(fill, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = tint)
    }
}

@Composable
internal fun PaymentRow(item: PaymentItem, overview: Boolean = false, onClick: () -> Unit) {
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
    val whenPaid = if (overview) dayName(localTime(item.payment.occurredAt).toLocalDate()) else time
    val line = listOfNotNull(stringResource(R.string.time_and_detail, whenPaid, detail), split).joinToString(" · ")
    EntryRow(
        title = item.title(),
        detail = line,
        amount = item.payment.signedAmount(),
        amountColor = if (overview) MaterialTheme.colorScheme.onSurface else item.amountColor(),
        leading = { PaymentIcon(item) },
        onClick = onClick
    )
}
