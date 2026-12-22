package app.tracksss.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.ledger.totalsOf
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OwnCategoryTest {
    private val db =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TracksssDatabase::class.java).build()
    private val payments = PaymentRepository(db)
    private var clock = 1_767_600_000_000L
    private val friend = OwnCategory("Friend")

    @After
    fun close() = db.close()

    private suspend fun paid(rupees: Int, name: String): Long {
        clock += 3_600_000
        val body = "Rs.$rupees debited from A/c XX1234 to $name. Ref ${clock / 1000}"
        val alert = IncomingAlert(AlertSource.SMS, "VM-TESTBK", body, clock, null, null)
        return payments.process(listOf(alert), PaymentOrigin.AUTOMATIC).single()
    }

    private suspend fun categoryOf(id: Long): Category? = payments.payments.first().single { it.id == id }.category

    private suspend fun list() = payments.categories.first().map { it.name }

    @Test
    fun `a new category covers past and future payments with that name`() = runTest {
        val first = paid(100, "RAVI KUMAR")
        val second = paid(50, "RAVI KUMAR")
        assertNull(categoryOf(first))
        payments.setCategory(first, friend, forEveryPayment = true)
        assertEquals(
            listOf<Category?>(friend, friend, friend),
            listOf(first, second, paid(7, "Ravi Kumar")).map {
                categoryOf(it)
            }
        )
        assertEquals(listOf("Friend"), list())
        val totals = totalsOf(payments.payments.first().map { it.toLedgerItem() })
        assertEquals(mapOf<Category?, Money>(friend to Money(15_700)), totals.byCategory)
    }

    @Test
    fun `other spellings of a name don't add another category`() = runTest {
        val ids = listOf(paid(1, "A SHOP"), paid(2, "B SHOP"))
        payments.setCategory(ids[0], friend, forEveryPayment = false)
        payments.setCategory(ids[1], OwnCategory("  friend "), forEveryPayment = false)
        assertEquals(listOf("Friend"), list())
        assertEquals(friend, categoryOf(ids[1]))
    }

    @Test
    fun `a blank name changes nothing`() = runTest {
        val id = paid(1, "A SHOP")
        payments.setCategory(id, OwnCategory("  "), forEveryPayment = true)
        assertNull(categoryOf(id))
        assertEquals(emptyList(), list())
    }

    @Test
    fun `renaming applies everywhere`() = runTest {
        val one = paid(1, "A SHOP")
        val all = paid(2, "RAVI")
        payments.setCategory(one, friend, forEveryPayment = false)
        payments.setCategory(all, friend, forEveryPayment = true)
        payments.renameCategory(friend, "friend")
        payments.renameCategory(OwnCategory("friend"), "Close friends")
        assertEquals(listOf("Close friends"), list())
        assertEquals(setOf<Category?>(OwnCategory("Close friends")), setOf(categoryOf(one), categoryOf(all)))
        payments.renameCategory(OwnCategory("Close friends"), " ")
        assertEquals(listOf("Close friends"), list())
    }

    @Test
    fun `renaming to another category joins the two`() = runTest {
        val a = paid(1, "A SHOP")
        val b = paid(2, "B SHOP")
        payments.setCategory(a, friend, forEveryPayment = true)
        payments.setCategory(b, OwnCategory("Mates"), forEveryPayment = true)
        payments.renameCategory(OwnCategory("Mates"), "FRIEND")
        assertEquals(listOf("Friend"), list())
        assertEquals(friend, categoryOf(b))
    }

    @Test
    fun `deleting keeps the payments and brings back the automatic category`() = runTest {
        val swiggy = paid(1, "SWIGGY")
        val ravi = paid(2, "RAVI")
        payments.setCategory(swiggy, friend, forEveryPayment = true)
        payments.setCategory(ravi, friend, forEveryPayment = false)
        payments.deleteCategory(friend)
        assertEquals(emptyList(), list())
        assertEquals(BuiltInCategory.FOOD, categoryOf(swiggy))
        assertNull(categoryOf(ravi))
        assertEquals(2, payments.payments.first().size)
    }
}
