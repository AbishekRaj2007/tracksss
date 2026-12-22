package app.tracksss.core.ledger

import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Each test is a row of the money rules table in PLAN.md section 4. */
class TotalsTest {
    private fun out(
        rupees: Long,
        category: Category? = null,
        kind: PaymentKind = PaymentKind.NORMAL,
        cash: Boolean = false
    ) = LedgerItem(Money(rupees * 100), Direction.DEBIT, kind, category, cash)

    private fun into(rupees: Long, category: Category? = null, kind: PaymentKind = PaymentKind.NORMAL) =
        LedgerItem(Money(rupees * 100), Direction.CREDIT, kind, category, false)

    private fun split(vararg parts: Pair<Category?, Money>) = mapOf(*parts)

    private fun rupees(amount: Long) = Money(amount * 100)

    @Test
    fun `debits are spending and credits are income`() {
        val totals =
            totalsOf(listOf(out(320, BuiltInCategory.FOOD), out(80, BuiltInCategory.FOOD), out(50), into(40_000)))
        assertEquals(rupees(450), totals.spent)
        assertEquals(rupees(40_000), totals.received)
        assertEquals(split(BuiltInCategory.FOOD to rupees(400), null to rupees(50)), totals.byCategory)
    }

    @Test
    fun `transfers between own accounts and card bills count as neither`() {
        val kinds = listOf(PaymentKind.SELF_TRANSFER, PaymentKind.CARD_BILL)
        val totals = totalsOf(kinds.flatMap { listOf(out(8_000, kind = it), into(8_000, kind = it)) })
        assertEquals(Totals(Money(0), Money(0), emptyMap()), totals)
    }

    @Test
    fun `a refund reduces its category and is not income`() {
        val totals = totalsOf(
            listOf(
                out(640, BuiltInCategory.FOOD),
                out(100, BuiltInCategory.FOOD),
                into(640, BuiltInCategory.FOOD, PaymentKind.REFUND)
            )
        )
        assertEquals(rupees(100), totals.spent)
        assertEquals(Money(0), totals.received)
        assertEquals(split(BuiltInCategory.FOOD to rupees(100)), totals.byCategory)
    }

    @Test
    fun `a withdrawal is cash spending until cash entries say where it went`() {
        val withdrawal = out(5_000, kind = PaymentKind.ATM)
        assertEquals(split(BuiltInCategory.CASH to rupees(5_000)), totalsOf(listOf(withdrawal)).byCategory)

        val explained = totalsOf(listOf(withdrawal, out(1_200, BuiltInCategory.GROCERIES, cash = true)))
        assertEquals(rupees(5_000), explained.spent)
        assertEquals(
            split(BuiltInCategory.CASH to rupees(3_800), BuiltInCategory.GROCERIES to rupees(1_200)),
            explained.byCategory
        )
    }

    @Test
    fun `cash spending beyond the withdrawals raises the total`() {
        val totals = totalsOf(
            listOf(out(500, kind = PaymentKind.ATM), out(700, BuiltInCategory.FOOD, cash = true))
        )
        assertEquals(rupees(700), totals.spent)
        assertEquals(split(BuiltInCategory.FOOD to rupees(700)), totals.byCategory)
    }

    @Test
    fun `loans and repayments are neither spending nor income`() {
        val totals = totalsOf(
            listOf(
                out(500, kind = PaymentKind.LENT),
                into(200, kind = PaymentKind.REPAYMENT),
                into(800, kind = PaymentKind.BORROWED),
                out(800, kind = PaymentKind.REPAYMENT)
            )
        )
        assertEquals(Totals(Money(0), Money(0), emptyMap()), totals)
    }

    @Test
    fun `cash that was lent is not cash spending`() {
        val withdrawal = out(2_000, kind = PaymentKind.ATM)
        val totals = totalsOf(listOf(withdrawal, out(500, kind = PaymentKind.LENT, cash = true)))
        assertEquals(split(BuiltInCategory.CASH to rupees(1_500)), totals.byCategory)
        assertEquals(Money(0), totalsOf(listOf(out(500, kind = PaymentKind.LENT, cash = true))).spent)
    }

    @Test
    fun `only your share of a split is spending`() {
        val dinner = out(1_200, BuiltInCategory.FOOD).copy(yourShare = rupees(400))
        assertEquals(split(BuiltInCategory.FOOD to rupees(400)), totalsOf(listOf(dinner)).byCategory)
    }

    @Test
    fun `a split paid in cash uses up the whole amount of cash`() {
        val dinner = out(1_200, BuiltInCategory.FOOD, cash = true).copy(yourShare = rupees(400))
        val totals = totalsOf(listOf(out(2_000, kind = PaymentKind.ATM), dinner))
        assertEquals(split(BuiltInCategory.FOOD to rupees(400), BuiltInCategory.CASH to rupees(800)), totals.byCategory)
    }

    @Test
    fun `categories always add up to the total`() {
        val random = Random(seed = 3)
        repeat(2_000) {
            val items = List(random.nextInt(0, 30)) {
                LedgerItem(
                    Money(random.nextLong(1, 1_000_000)),
                    Direction.entries.random(random),
                    PaymentKind.entries.random(random),
                    (BuiltInCategory.entries + null).random(random),
                    random.nextBoolean()
                )
            }
            val totals = totalsOf(items)
            assertEquals(totals.spent.paise, totals.byCategory.values.sumOf { it.paise })
        }
    }
}
