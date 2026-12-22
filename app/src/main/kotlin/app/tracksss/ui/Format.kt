package app.tracksss.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.AlertEntity
import app.tracksss.data.PaymentEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.ui.apps.appName
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun localTime(millis: Long): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

fun dateAndTime(millis: Long): String =
    localTime(millis).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))

@Composable
fun dayName(day: LocalDate): String = when (day) {
    LocalDate.now() -> stringResource(R.string.today)
    LocalDate.now().minusDays(1) -> stringResource(R.string.yesterday)
    else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}

@Composable
fun PaymentEntity.signedAmount(): String =
    stringResource(if (direction == Direction.DEBIT) R.string.amount_out else R.string.amount_in, amount.format())

@Composable
fun PaymentItem.title(): String = name
    ?: stringResource(R.string.friend_paid).takeIf { paidByFriend }
    ?: payment.accountEnding?.let { stringResource(R.string.account_ending, it) }
    ?: stringResource(if (payment.direction == Direction.DEBIT) R.string.money_out else R.string.money_in)

/** Negative when refunds are larger than spending. */
@Composable
fun Money.rupees(): String = if (paise <
    0
) {
    stringResource(R.string.amount_out, (Money(0) - this).format())
} else {
    stringResource(R.string.amount, format())
}

/** "Ravi owes you ₹500", "You owe Arun ₹800" or "Ravi: settled". */
@Composable
fun PersonBalance.summary(): String = when {
    balance.paise > 0 -> stringResource(R.string.owes_you, name, balance.rupees())
    balance.paise < 0 -> stringResource(R.string.you_owe_person, name, (Money(0) - balance).rupees())
    else -> stringResource(R.string.settled_person, name)
}

/** The SMS sender, or the name of the app that showed the notification. */
@Composable
fun AlertEntity.senderName(): String {
    if (source == AlertSource.SMS) return sender
    val context = LocalContext.current
    return remember(sender) { appName(context, sender) }
}

fun YearMonth.label(): String = format(DateTimeFormatter.ofPattern("LLLL yyyy"))

@Composable
fun kindLabel(kind: PaymentKind, direction: Direction): String = stringResource(kindText(kind, direction))

/** The string resource, for text that isn't on a screen. */
fun kindText(kind: PaymentKind, direction: Direction): Int = when (kind) {
    PaymentKind.NORMAL -> if (direction == Direction.DEBIT) R.string.kind_spending else R.string.kind_income

    PaymentKind.ATM -> R.string.kind_atm

    PaymentKind.REFUND -> R.string.kind_refund

    PaymentKind.CARD_BILL -> R.string.kind_card_bill

    PaymentKind.SELF_TRANSFER -> R.string.kind_self_transfer

    PaymentKind.LENT -> R.string.kind_lent

    PaymentKind.BORROWED -> R.string.kind_borrowed

    PaymentKind.REPAYMENT ->
        if (direction == Direction.DEBIT) R.string.kind_paid_back else R.string.kind_got_back
}

@Composable
fun categoryLabel(category: Category?): String = categoryName(category) { stringResource(it) }

/** @param text looks up a string resource. Inline, so it works both on a screen and outside one. */
inline fun categoryName(category: Category?, text: (Int) -> String): String =
    if (category is OwnCategory) category.name else text(categoryText(category as BuiltInCategory?))

fun categoryText(category: BuiltInCategory?): Int = when (category) {
    BuiltInCategory.FOOD -> R.string.category_food
    BuiltInCategory.GROCERIES -> R.string.category_groceries
    BuiltInCategory.TRAVEL -> R.string.category_travel
    BuiltInCategory.SHOPPING -> R.string.category_shopping
    BuiltInCategory.BILLS -> R.string.category_bills
    BuiltInCategory.RENT -> R.string.category_rent
    BuiltInCategory.HEALTH -> R.string.category_health
    BuiltInCategory.EDUCATION -> R.string.category_education
    BuiltInCategory.ENTERTAINMENT -> R.string.category_entertainment
    BuiltInCategory.PERSONAL_CARE -> R.string.category_personal_care
    BuiltInCategory.FEES -> R.string.category_fees
    BuiltInCategory.CASH -> R.string.category_cash
    BuiltInCategory.OTHER -> R.string.category_other
    null -> R.string.category_none
}

/** What the user typed as an amount, or null if it isn't one. */
fun parseAmount(text: String): Money? {
    val number = text.replace(",", "").trim().toBigDecimalOrNull() ?: return null
    if (number <= BigDecimal.ZERO || number.scale() > 2 || number.precision() > MAX_DIGITS) return null
    return Money(number.movePointRight(2).longValueExact())
}

private const val MAX_DIGITS = 14
