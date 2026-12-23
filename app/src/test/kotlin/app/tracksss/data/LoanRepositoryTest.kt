package app.tracksss.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.Money
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.ledger.totalsOf
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LoanRepositoryTest {
    private val db =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TracksssDatabase::class.java).build()
    private val payments = PaymentRepository(db)
    private val loans = LoanRepository(db, payments.payments)
    private var clock = 1_767_600_000_000L

    @After
    fun close() = db.close()

    /** Receives an alert an hour after the previous one and returns its payment. */
    private suspend fun receive(text: String): Long {
        clock += 3_600_000
        val body = "$text Ref ${clock / 1000}"
        return payments.process(
            listOf(IncomingAlert(AlertSource.SMS, "VM-TESTBK", body, clock, null, null)),
            PaymentOrigin.AUTOMATIC
        ).single()
    }

    private suspend fun paid(rupees: Int, name: String) = receive("Rs.$rupees debited from A/c XX1234 to $name.")

    private suspend fun got(rupees: Int, name: String) = receive("Rs.$rupees credited to A/c XX1234 from $name.")

    private suspend fun balances() = loans.people.first().associate { it.name to it.balance.paise / 100 }

    private suspend fun questions() = loans.questions.first().map { it.item.id to it.person.name }

    private suspend fun totals() = totalsOf(payments.payments.first().map { it.toLedgerItem() })

    @Test
    fun `lend 500, get 200 back, and 300 is owed with totals unchanged`() = runTest {
        loans.record(paid(500, "RAVI KUMAR"), PaymentKind.LENT, "Ravi")
        val back = got(200, "RAVI KUMAR")
        assertEquals(listOf(back to "Ravi"), questions())
        loans.record(back, PaymentKind.REPAYMENT, "Ravi")
        assertEquals(mapOf("Ravi" to 300L), balances())
        assertTrue(questions().isEmpty())
        assertEquals(Money(0) to Money(0), totals().let { it.spent to it.received })
    }

    @Test
    fun `borrowing and paying back works the same way`() = runTest {
        loans.record(got(800, "ARUN"), PaymentKind.BORROWED, "Arun")
        assertEquals(mapOf("Arun" to -800L), balances())
        val back = paid(800, "ARUN")
        assertEquals(listOf(back to "Arun"), questions())
        loans.record(back, PaymentKind.REPAYMENT, "arun")
        assertEquals(mapOf("Arun" to 0L), balances())
    }

    @Test
    fun `nothing is recorded or asked for unrelated payments`() = runTest {
        got(100, "RAVI KUMAR")
        loans.record(paid(500, "RAVI KUMAR"), PaymentKind.LENT, "Ravi")
        paid(50, "RAVI KUMAR")
        got(70, "RAVINDRA")
        got(500, "ACME")
        assertTrue(questions().isEmpty())
        assertEquals(mapOf("Ravi" to 500L), balances())
    }

    @Test
    fun `a no is remembered`() = runTest {
        loans.record(paid(500, "RAVI KUMAR"), PaymentKind.LENT, "Ravi")
        loans.notARepayment(got(200, "RAVI KUMAR"))
        assertTrue(questions().isEmpty())
        assertEquals(mapOf("Ravi" to 500L), balances())
    }

    @Test
    fun `a repayment from another name is remembered, but a shop paid for a friend is not`() = runTest {
        loans.record(paid(900, "PIZZA PLACE"), PaymentKind.LENT, "Ravi")
        got(100, "PIZZA PLACE")
        assertTrue(questions().isEmpty())
        loans.record(got(300, "R K TRADERS"), PaymentKind.REPAYMENT, "Ravi")
        val again = got(300, "R K TRADERS")
        assertEquals(listOf(again to "Ravi"), questions())
    }

    @Test
    fun `does not choose between two people with the same first name`() = runTest {
        loans.recordCash(Money(100), Direction.DEBIT, PaymentKind.LENT, "Ravi A", null, clock)
        loans.recordCash(Money(100), Direction.DEBIT, PaymentKind.LENT, "Ravi B", null, clock)
        got(100, "RAVI KUMAR")
        assertTrue(questions().isEmpty())
    }

    @Test
    fun `recording again replaces the earlier entry`() = runTest {
        val payment = paid(500, "RAVI KUMAR")
        loans.record(payment, PaymentKind.LENT, "Ravi")
        loans.record(payment, PaymentKind.LENT, "Priya")
        assertEquals(mapOf("Ravi" to 0L, "Priya" to 500L), balances())
    }

    @Test
    fun `changing the kind or removing the payment undoes the loan`() = runTest {
        val first = paid(500, "RAVI KUMAR")
        loans.record(first, PaymentKind.LENT, "Ravi")
        payments.setKind(first, PaymentKind.NORMAL)
        assertEquals(mapOf("Ravi" to 0L), balances())
        assertEquals(Money(50_000), totals().spent)
        loans.record(first, PaymentKind.LENT, "Ravi")
        payments.remove(first)
        assertEquals(mapOf("Ravi" to 0L), balances())
    }

    @Test
    fun `cash loans are kept out of spending`() = runTest {
        loans.recordCash(Money(50_000), Direction.DEBIT, PaymentKind.LENT, "Ravi", 20_500, clock)
        loans.recordCash(Money(20_000), Direction.CREDIT, PaymentKind.REPAYMENT, "Ravi", null, clock + 1)
        assertEquals(mapOf("Ravi" to 300L), balances())
        assertEquals(Money(0), totals().spent)
        assertEquals(listOf(null, 20_500L), loans.entries.first().map { it.entry.dueOn })
    }

    @Test
    fun `renaming to an existing person joins them`() = runTest {
        loans.record(paid(500, "RAVI KUMAR"), PaymentKind.LENT, "Ravi")
        loans.recordCash(Money(10_000), Direction.DEBIT, PaymentKind.LENT, "Rvai", null, clock)
        val typo = loans.people.first().single { it.name == "Rvai" }
        loans.renamePerson(typo.id, " ravi ")
        assertEquals(mapOf("Ravi" to 600L), balances())
    }

    @Test
    fun `reminders stop once the debt is settled`() = runTest {
        val entry = loans.record(paid(500, "RAVI KUMAR"), PaymentKind.LENT, "Ravi", dueOn = 20_500)!!
        assertEquals(Money(50_000), assertNotNull(loans.stillOwed(entry)).balance)
        loans.record(got(500, "RAVI KUMAR"), PaymentKind.REPAYMENT, "Ravi")
        assertNull(loans.stillOwed(entry))
        assertNull(loans.stillOwed(999))
    }

    @Test
    fun `a cash payment is never merged with a bank alert`() = runTest {
        payments.addCash(Money(50_000), "", null, clock + 3_600_000)
        paid(500, "CITY METRO")
        assertEquals(2, payments.payments.first().size)
    }

    @Test
    fun `merging duplicates keeps the loan`() = runTest {
        val body = "Rs.500 debited from A/c XX1234 to RAVI KUMAR."
        val ids = listOf(0L, 60_000L).map {
            payments.process(
                listOf(IncomingAlert(AlertSource.SMS, "VM-TESTBK", body, clock + it, null, clock + it)),
                PaymentOrigin.AUTOMATIC
            ).single()
        }
        loans.record(ids[1], PaymentKind.LENT, "Ravi")
        payments.confirmSame(ids[1])
        assertEquals(mapOf("Ravi" to 500L), balances())
        assertEquals(PaymentKind.LENT, payments.payments.first().single().kind)
    }

    @Test
    fun shortNamesAndAliasesRecheckHistoryWithoutDoubleCounting() = runTest {
        val bill = paid(100, "CAFE")
        val full = got(40, "DEV ANAND")
        val partial = got(15, "TESTSENDER")
        loans.split(bill, listOf("Anand" to Money(4000), "Jay" to Money(2500)))
        val anand = loans.people.first().first { it.name == "Anand" }
        assertEquals(listOf(full to "Anand"), questions())
        assertTrue(loans.addAlias(anand.id, "TestSender"))
        assertEquals(listOf(partial to "Anand", full to "Anand"), questions())
        assertTrue(loans.confirm(partial, anand.id))
        assertTrue(!loans.confirm(partial, anand.id))
        assertTrue(!loans.confirm(full, anand.id))
        val rest = got(25, "TESTSENDER")
        assertEquals(listOf(rest to "Anand"), questions())
        assertTrue(loans.confirm(rest, anand.id, bill))
        assertEquals(mapOf("Anand" to 0L, "Jay" to 25L), balances())
    }

    @Test
    fun trustRequiresExplicitOptInAndOnlyAppliesToNewExactCredits() = runTest {
        loans.split(paid(90, "CAFE"), listOf("Anand" to Money(4000)))
        val person = loans.people.first().single()
        loans.addAlias(person.id, "TestSender")
        val previous = got(40, "TESTSENDER")
        loans.autoSettle(listOf(previous))
        assertEquals(40L, balances()["Anand"])
        loans.trust(loans.aliases.first().single(), clock)
        loans.autoSettle(listOf(previous))
        loans.autoSettle(listOf(got(10, "TESTSENDER")))
        loans.autoSettle(listOf(got(40, "DEV ANAND")))
        assertEquals(40L, balances()["Anand"])
        loans.autoSettle(listOf(got(40, "TESTSENDER")))
        assertEquals(0L, balances()["Anand"])
    }

    @Test
    fun splitCashAndManualBankLinkOnlyAffectTheChosenShare() = runTest {
        val one = paid(100, "STORE")
        val two = paid(80, "CAFE")
        listOf(one, two).forEach { loans.split(it, listOf("Anand" to Money(4000))) }
        val id = loans.people.first().single().id
        assertTrue(loans.settleCash(id, two, Money(1500), ++clock))
        assertTrue(!loans.settleCash(id, two, Money(2600), ++clock))
        val incoming = got(25, "TESTSENDER")
        assertTrue(loans.confirm(incoming, id, two))
        assertEquals(mapOf(one to Money(4000)), openShares(db.loans().entriesFor(id)))
        assertEquals(40L, balances()["Anand"])
        val again = got(40, "TESTSENDER")
        assertEquals(listOf(again to "Anand"), questions())
    }

    @Test
    fun mergedIdentitiesRemainLinkedAndCannotBeTakenOver() = runTest {
        loans.split(paid(100, "CAFE"), listOf("Anand" to Money(4000), "Dev Anand" to Money(2500)))
        val people = loans.people.first().associateBy { it.name }
        val anand = people.getValue("Anand")
        val other = people.getValue("Dev Anand")
        loans.addAlias(other.id, "TestSender")
        assertTrue(!loans.addAlias(anand.id, "TestSender"))
        loans.renamePerson(other.id, anand.name)
        assertEquals(65L, balances()["Anand"])
        assertEquals(setOf("DEV ANAND", "TESTSENDER"), loans.aliases.first().map { it.merchantKey }.toSet())
        val received = got(25, "TESTSENDER")
        assertEquals(listOf(received to "Anand"), questions())
        loans.removeAlias(loans.aliases.first().single { it.merchantKey == "TESTSENDER" })
        assertTrue(questions().isEmpty())
    }

    @Test
    fun exactHandlesAndHistoricalImportsStaySeparate() = runTest {
        val bill = paid(100, "CAFE")
        loans.split(bill, listOf("Dee" to Money(4000)))
        val id = loans.people.first().single().id
        loans.addAlias(id, "d.123@bank")
        loans.trust(loans.aliases.first().single(), clock)
        got(40, "d.123@other")
        assertTrue(questions().isEmpty())
        val incoming = got(40, "d.123@bank")
        val row = db.payments().get(incoming)!!
        db.payments().update(row.copy(origin = PaymentOrigin.IMPORT))
        loans.autoSettle(listOf(incoming))
        assertEquals(listOf(incoming to "Dee"), questions())
        db.payments().update(row.copy(possibleDuplicateOf = bill))
        assertTrue(!loans.confirm(incoming, id))
        assertTrue(questions().isEmpty())
        assertEquals(40L, balances()["Dee"])
    }

    @Test
    fun renamingKeepsTheOldNameForFutureSplits() = runTest {
        loans.split(paid(90, "SHOP"), listOf("Mira Rao" to Money(4000)))
        val id = loans.people.first().single().id
        loans.renamePerson(id, "M")
        loans.split(paid(90, "SHOP"), listOf("Mira Rao" to Money(2000)))
        assertEquals(mapOf("M" to 60L), balances())
        val incoming = got(60, "MIRA RAO")
        assertEquals(listOf(incoming to "M"), questions())
    }

    @Test
    fun voicePreviewCannotOverwriteAnExistingSplitOrChangedPayment() = runTest {
        val first = paid(60, "CAFE")
        val next = paid(60, "STORE")
        got(60, "FRIEND")
        val items = payments.payments.first()
        assertEquals(listOf(next), voicePayments(items, null, Money(6000), clock - 3600000).map { it.id })
        assertTrue(voicePayments(items, null, Money(6000), clock).isEmpty())
        assertTrue(voicePayments(items, first, Money(5000), clock).isEmpty())
        val preview = voicePayments(items, first, null, clock).single()
        val shares = listOf("Mira" to Money(2000), "Ravi" to Money(2000))
        assertTrue(loans.splitFromVoice(preview, shares, emptyMap()))
        assertTrue(!loans.splitFromVoice(preview, shares, emptyMap()))
        val other = items.single { it.id == next }
        payments.setKind(next, PaymentKind.SELF_TRANSFER)
        assertTrue(!loans.splitFromVoice(other, shares, emptyMap()))
        assertEquals(mapOf("Mira" to 20L, "Ravi" to 20L), balances())
    }

    @Test
    fun pendingSplitWaitsForDebitThenAppliesExactlyOnce() = runTest {
        val at = clock + 3_600_000
        val shares = listOf("Mira" to Money(2000), "Ravi" to Money(2000))
        assertTrue(loans.queueVoice(Money(6000), shares, emptyMap(), at))
        assertTrue(balances().isEmpty())
        got(60, "CAFE")
        assertEquals(1, loans.pendingSplits.first().size)
        clock = at - 3_600_000 + 1000
        paid(65, "SHOP")
        assertTrue(balances().isEmpty())
        clock = at - 3_600_000 + 2000
        val id = paid(60, "CAFE")
        assertTrue(loans.pendingSplits.first().isEmpty())
        assertEquals(mapOf("Mira" to 20L, "Ravi" to 20L), balances())
        assertEquals(Money(2000), payments.payments.first().single { it.id == id }.yourShare)
        paid(60, "CAFE")
        assertEquals(2, db.loans().entries().size)
    }

    @Test
    fun conflictingDraftsRequireManualChoiceAndStaleDebitsAreIgnored() = runTest {
        paid(60, "SHOP")
        val at = clock + 3_600_000
        for (name in listOf("Mira", "Ravi")) {
            loans.queueVoice(Money(6000), listOf(name to Money(2500)), emptyMap(), at)
        }
        val id = paid(60, "CAFE")
        assertTrue(balances().isEmpty())
        val drafts = loans.pendingSplits.first()
        assertEquals(2, drafts.size)
        val item = payments.payments.first().single { it.id == id }
        assertTrue(loans.linkPending(drafts.first().id, item))
        assertTrue(!loans.linkPending(drafts.first().id, item))
        loans.discardPending(drafts.last().id)
        assertTrue(loans.pendingSplits.first().isEmpty())
        assertEquals(1, db.loans().entries().size)
    }

    @Test
    fun debitArrivingDuringConfirmationIsMatched() = runTest {
        paid(60, "CAFE")
        loans.queueVoice(Money(6000), listOf("Mira" to Money(2500)), emptyMap(), clock - 10_000)
        assertTrue(loans.pendingSplits.first().isEmpty())
        assertEquals(mapOf("Mira" to 25L), balances())
    }

    @Test
    fun learnedNamesResolveForVoiceWithoutMatchingBankCredits() = runTest {
        val bill = paid(100, "CAFE")
        loans.split(bill, listOf("Mira" to Money(4000), "Ravi" to Money(2500)))
        val people = loans.people.first()
        val mira = people.first { it.name == "Mira" }
        val ravi = people.first { it.name == "Ravi" }
        assertTrue(loans.addAlias(mira.id, "Meera Rao", voiceOnly = true))
        assertTrue(!loans.addAlias(ravi.id, "Meera Rao", voiceOnly = true))
        val alias = loans.aliases.first().single()
        assertEquals("Mira", voiceNames(people, listOf(alias))["Meera Rao"])
        got(40, "MEERA RAO")
        assertTrue(questions().isEmpty())
        loans.removeAlias(alias)
        assertTrue(loans.aliases.first().isEmpty())
    }

    @Test
    fun groupsKeepMembershipWhenPeopleMergeAndRejectConflictingNames() = runTest {
        val bill = paid(100, "CAFE")
        loans.split(bill, listOf("Mira" to Money(4000), "Ravi" to Money(2500)))
        val ids = loans.people.first().associate { it.name to it.id }
        val mira = ids.getValue("Mira")
        val ravi = ids.getValue("Ravi")
        assertTrue(!loans.saveGroup(null, "Mira", listOf(ravi)))
        assertTrue(loans.saveGroup(null, "Office Friends", listOf(mira, ravi)))
        val group = loans.friendGroups.first().single()
        assertTrue(!loans.saveGroup(null, "office friends", listOf(ravi)))
        loans.renamePerson(mira, "Ravi")
        assertEquals(listOf(ravi), loans.friendGroups.first().single().memberIds)
        assertTrue(loans.saveGroup(group.id, "Lunch Friends", listOf(ravi)))
        assertEquals("Lunch Friends", loans.friendGroups.first().single().name)
        loans.deleteGroup(group.id)
        assertTrue(loans.friendGroups.first().isEmpty())
    }

    @Test
    fun voiceCashRepaymentChecksDirectionAndCurrentBalance() = runTest {
        val bill = paid(100, "CAFE")
        loans.split(bill, listOf("Mira" to Money(4000)))
        val person = loans.people.first().single()
        assertTrue(!loans.repayInCash(person.id, Money(1000), received = false, at = clock))
        assertTrue(!loans.repayInCash(person.id, Money(5000), received = true, at = clock))
        assertTrue(loans.repayInCash(person.id, Money(2500), received = true, at = clock))
        assertTrue(!loans.repayInCash(person.id, Money(2500), received = true, at = clock))
        assertEquals(mapOf("Mira" to 15L), balances())
        assertEquals(Money(0), totals().received)
    }
}
