package app.tracksss.backup

import android.content.Context
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.export.csvOf
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.ui.categoryName
import app.tracksss.ui.kindText
import app.tracksss.ui.localTime
import java.time.format.DateTimeFormatter

private val date = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private val time = DateTimeFormatter.ofPattern("HH:mm")

private val headings = listOf(
    R.string.csv_date,
    R.string.csv_time,
    R.string.csv_name,
    R.string.money_out,
    R.string.money_in,
    R.string.csv_your_share,
    R.string.category_label,
    R.string.kind_label,
    R.string.csv_people,
    R.string.csv_account,
    R.string.csv_reference,
    R.string.csv_cash
)

/** Every payment as a spreadsheet file, oldest first. The alert text is left out. */
fun paymentsCsv(context: Context, payments: List<PaymentItem>, people: Map<Long, String>): ByteArray {
    val rows = payments.sortedBy { it.payment.occurredAt }.map { item ->
        val payment = item.payment
        val isDebit = payment.direction == Direction.DEBIT
        val at = localTime(payment.occurredAt)
        val isOwnSpending = item.kind == PaymentKind.NORMAL && isDebit
        listOf(
            at.format(date),
            at.format(time),
            item.name.orEmpty(),
            // A friend paid this one, so no money left the user's account.
            if (isDebit && !item.paidByFriend) payment.amount.plain() else "",
            if (isDebit) "" else payment.amount.plain(),
            if (isOwnSpending) item.yourShare.plain() else "",
            if (item.isSpending || item.category != null) categoryName(item.category, context::getString) else "",
            context.getString(kindText(item.kind, payment.direction)),
            item.entries.joinToString("; ") { "${people[it.personId].orEmpty()} ${Money(it.amountPaise).plain()}" },
            payment.accountEnding.orEmpty(),
            payment.reference.orEmpty(),
            if (payment.inCash) context.getString(R.string.yes) else ""
        )
    }
    // Without this mark, Excel misreads names that aren't in English letters.
    return ("\uFEFF" + csvOf(listOf(headings.map(context::getString)) + rows)).toByteArray()
}
