package app.tracksss.core.dedupe

import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SMS = "sms"
private const val PAY_APP = "app.testpay"
private const val BANK_APP = "app.testbank"

class DuplicateFinderTest {
    private val minute = 60_000L
    private val day = 24 * 60 * minute
    private val start = 1_000 * day

    private fun incoming(
        at: Long = start,
        reference: String? = null,
        source: String = SMS,
        amount: Long = 32_000,
        direction: Direction = Direction.DEBIT,
        name: String? = null
    ) = IncomingPayment(Money(amount), direction, at, reference, source, name)

    private fun existing(
        id: Long = 1,
        at: Long = start,
        reference: String? = null,
        sources: Set<String> = setOf(SMS),
        amount: Long = 32_000,
        direction: Direction = Direction.DEBIT,
        name: String? = null
    ) = ExistingPayment(id, Money(amount), direction, at, reference, sources, name)

    @Test
    fun `the same reference within three days is the same payment`() {
        val old = existing(reference = "111111")
        assertEquals(Match.Same(1), DuplicateFinder.find(incoming(start + 3 * day, "111111"), listOf(old)))
        assertEquals(Match.None, DuplicateFinder.find(incoming(start + 3 * day + 1, "111111"), listOf(old)))
    }

    @Test
    fun `different references are always separate payments`() {
        val old = existing(reference = "111111")
        assertEquals(Match.None, DuplicateFinder.find(incoming(start, "222222"), listOf(old)))
        assertEquals(
            Match.None,
            DuplicateFinder.find(incoming(start, "222222", PAY_APP), listOf(old))
        )
    }

    @Test
    fun `an SMS and a notification within ten minutes are the same payment, in either order`() {
        val sms = existing(reference = "111111")
        val fromApp = incoming(start + 10 * minute, source = PAY_APP)
        assertEquals(Match.Same(1), DuplicateFinder.find(fromApp, listOf(sms)))

        val notification = existing(sources = setOf(PAY_APP))
        assertEquals(Match.Same(1), DuplicateFinder.find(incoming(start - 10 * minute, "111111"), listOf(notification)))
    }

    @Test
    fun `an SMS and a notification more than ten minutes apart are separate`() {
        val fromApp = incoming(start + 10 * minute + 1, source = PAY_APP)
        assertEquals(Match.None, DuplicateFinder.find(fromApp, listOf(existing())))
    }

    @Test
    fun `asks when two messages from one source look alike and a reference is missing`() {
        assertEquals(Match.Unsure(1), DuplicateFinder.find(incoming(start + minute), listOf(existing())))
        assertEquals(Match.Unsure(1), DuplicateFinder.find(incoming(start + minute, "111111"), listOf(existing())))
    }

    @Test
    fun `a different amount or direction never matches`() {
        val old = existing(reference = "111111")
        assertEquals(Match.None, DuplicateFinder.find(incoming(reference = "111111", amount = 1), listOf(old)))
        assertEquals(
            Match.None,
            DuplicateFinder.find(incoming(reference = "111111", direction = Direction.CREDIT), listOf(old))
        )
    }

    @Test
    fun `two equal payments each keep their own notification`() {
        val first = existing(id = 1, reference = "111111", sources = setOf(SMS, PAY_APP))
        val second = existing(id = 2, at = start + 2 * minute, reference = "222222")
        val fromApp = incoming(start + minute / 2, source = PAY_APP)
        assertEquals(Match.Same(2), DuplicateFinder.find(fromApp, listOf(first, second)))
    }

    @Test
    fun `alerts from two apps are the same payment, but two from one app are not certain`() {
        val fromPayApp = existing(sources = setOf(PAY_APP))
        assertEquals(
            Match.Same(1),
            DuplicateFinder.find(incoming(start + minute, source = BANK_APP), listOf(fromPayApp))
        )
        assertEquals(
            Match.Unsure(1),
            DuplicateFinder.find(incoming(start + minute, source = PAY_APP), listOf(fromPayApp))
        )
    }

    @Test
    fun `asks when the names differ, unless the alerts came close together`() {
        val metro = existing(name = "CITY METRO")
        fun find(minutes: Long, name: String?) =
            DuplicateFinder.find(incoming(start + minutes * minute, source = PAY_APP, name = name), listOf(metro))
        assertEquals(Match.Unsure(1), find(3, "Tea Shop"))
        assertEquals(Match.Same(1), find(2, "Tea Shop"))
        assertEquals(Match.Unsure(1), find(3, "City Bakery"))
        assertEquals(Match.Same(1), find(9, "City Metro Rail Ltd"))
        assertEquals(Match.Same(1), find(9, "Metro"))
        assertEquals(Match.Same(1), find(9, "citymetro@okbank"))
        assertEquals(Match.Same(1), find(9, null))
    }

    @Test
    fun `prefers the payment with a fitting name over a closer one`() {
        val payments =
            listOf(existing(id = 1, name = "CITY METRO"), existing(id = 2, at = start - minute, name = "TEA SHOP"))
        assertEquals(Match.Same(2), DuplicateFinder.find(incoming(source = PAY_APP, name = "Tea Shop"), payments))
    }

    @Test
    fun `a matching reference beats a closer payment`() {
        val closer = existing(id = 1)
        val sameReference = existing(id = 2, at = start - day, reference = "111111")
        assertEquals(Match.Same(2), DuplicateFinder.find(incoming(reference = "111111"), listOf(closer, sameReference)))
    }
}
