package app.tracksss.backup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.LedgerEntryEntity
import app.tracksss.data.PaymentEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.PaymentOrigin
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PaymentsCsvTest {
    private fun item(
        id: Long,
        name: String?,
        direction: Direction = Direction.DEBIT,
        kind: PaymentKind = PaymentKind.NORMAL,
        category: Category? = null,
        owed: List<Long> = emptyList()
    ): PaymentItem {
        val at = LocalDateTime.of(2026, 12, id.toInt(), 9, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val payment = PaymentEntity(id, 120_050, direction, kind, at, "1234", name, "77", PaymentOrigin.IMPORT)
        val entries = owed.mapIndexed { i, amount -> LedgerEntryEntity(0, i + 1L, id, amount, at) }
        return PaymentItem(payment, name, kind, category, entries)
    }

    private fun lines(vararg items: PaymentItem): List<String> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val text = paymentsCsv(app, items.toList(), mapOf(1L to "Ravi", 2L to "Priya")).decodeToString()
        assertEquals('\uFEFF', text.first())
        return text.drop(1).trimEnd().lines().drop(1)
    }

    @Test
    fun `payments are listed oldest first`() {
        val lines = lines(
            item(2, "Salary, Dec", Direction.CREDIT),
            item(1, "Swiggy", category = BuiltInCategory.FOOD)
        )
        assertEquals("2026-12-01,09:05,Swiggy,1200.50,,1200.50,Food,Spending,,1234,77,", lines[0])
        assertEquals("2026-12-02,09:05,\"Salary, Dec\",,1200.50,,,Income,,1234,77,", lines[1])
    }

    @Test
    fun `a split shows your share and who owes the rest`() {
        val line = lines(item(3, "Pizza", category = BuiltInCategory.FOOD, owed = listOf(40_000, 40_000))).single()
        assertEquals("2026-12-03,09:05,Pizza,1200.50,,400.50,Food,Spending,Ravi 400.00; Priya 400.00,1234,77,", line)
    }

    @Test
    fun `a bill a friend paid is your spending but took no money from you`() {
        val line = lines(item(4, null, owed = listOf(-120_050))).single()
        assertEquals("2026-12-04,09:05,,,,1200.50,Not categorised,Spending,Ravi -1200.50,1234,77,", line)
    }

    @Test
    fun `a loan is not your spending`() {
        val line = lines(item(5, "Ravi", kind = PaymentKind.LENT, owed = listOf(120_050))).single()
        assertEquals("2026-12-05,09:05,Ravi,1200.50,,,,Lent,Ravi 1200.50,1234,77,", line)
    }
}
