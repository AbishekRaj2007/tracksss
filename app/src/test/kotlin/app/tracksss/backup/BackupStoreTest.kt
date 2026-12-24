package app.tracksss.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.IncomingAlert
import app.tracksss.data.LoanRepository
import app.tracksss.data.PaymentItem
import app.tracksss.data.PaymentOrigin
import app.tracksss.data.PaymentRepository
import app.tracksss.data.TracksssDatabase
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A backup is only worth having if it brings back everything, and a bad file must never cost the data already here. */
@RunWith(RobolectricTestRunner::class)
class BackupStoreTest {
    private inner class Phone {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TracksssDatabase::class.java)
            .build().also { opened += it }
        val payments = PaymentRepository(db)
        val loans = LoanRepository(db, payments.payments)
        val store = BackupStore(db)

        suspend fun items(): List<PaymentItem> = payments.payments.first()

        suspend fun balances() = loans.people.first().associate { it.name to it.balance }

        suspend fun restore(file: ByteArray) = store.restore(store.read(file.inputStream()))
    }

    private val opened = mutableListOf<TracksssDatabase>()
    private val old = Phone()

    @After
    fun close() = opened.forEach { it.close() }

    private fun sms(id: Long, text: String) =
        IncomingAlert(AlertSource.SMS, "VM-TESTBK", text, 1_767_600_000_000 + id * 3_600_000, null, id)

    private val inbox = listOf(
        sms(1, "Rs.320.00 debited from A/c XX1234 to SWIGGY. Ref 000000000001"),
        sms(2, "Rs.1200.00 debited from A/c XX1234 to पिज़्ज़ा \"Hut\" 🍕. Ref 000000000002"),
        sms(3, "Rs.500.00 debited from A/c XX1234 to RAVI KUMAR. Ref 000000000003"),
        sms(4, "Rs.90.00 debited from A/c XX1234 to CORNER SHOP. Ref 000000000004"),
        sms(5, "Rs.90.00 debited from A/c XX1234 to CORNER SHOP. Ref 000000000005")
    )

    /** One of everything the app can store. */
    private suspend fun Phone.fill() {
        val ids = payments.process(inbox, PaymentOrigin.IMPORT)
        loans.split(ids[1], listOf("Ravi" to Money(40_000), "Priya" to Money(40_001)))
        loans.record(ids[2], PaymentKind.LENT, "Ravi", dueOn = 21_000)
        payments.setCategory(ids[3], BuiltInCategory.RENT, forEveryPayment = true)
        payments.rename(ids[3], "Corner")
        payments.setCategory(ids[0], OwnCategory("Office \"lunch\""), forEveryPayment = false)
        payments.remove(ids[4])
        payments.addCash(Money(5_001), "Tea", null, 1_767_700_000_000)
        loans.recordFriendPaid(Money(80_000), "Arun", "Film", null, 1_767_700_000_001)
    }

    @Test
    fun pendingVoiceSurvivesBackupAndMatchesImportedAlertOnce() = runTest {
        val alert = inbox.first()
        old.loans.queueVoice(Money(32000), listOf("Mira" to Money(16000)), emptyMap(), alert.receivedAt)
        val new = Phone()
        new.restore(old.store.create(emptySet(), at = 42))
        assertEquals(old.db.pendingVoice().all(), new.db.pendingVoice().all())
        assertTrue(new.balances().isEmpty())
        repeat(2) { new.payments.process(listOf(alert), PaymentOrigin.IMPORT) }
        assertTrue(new.db.pendingVoice().all().isEmpty())
        assertEquals(mapOf("Mira" to Money(16000)), new.balances())
    }

    @Test
    fun dashboardSnapshotIncludesLedgerButOmitsPrivateBackupFields() = runTest {
        old.fill()
        val snapshot = old.store.dashboardSnapshot(at = 42)
        val json = JSONObject(snapshot.decodeToString())
        assertEquals(42L, json.getLong("createdAt"))
        assertEquals(1, json.getInt("tracksssBackup"))
        val tables = json.getJSONObject("tables")
        assertEquals(setOf("payment", "person", "ledger_entry", "merchant"), tables.keys().asSequence().toSet())
        val payment = tables.getJSONArray("payment").getJSONObject(0)
        assertTrue(payment.has("amountPaise"))
        assertTrue(!payment.has("accountEnding") && !payment.has("reference"))
        assertEquals(old.items().size, tables.getJSONArray("payment").length())
        assertEquals(old.db.loans().entries().size, tables.getJSONArray("ledger_entry").length())
    }

    private suspend fun backup(): ByteArray {
        old.fill()
        return old.store.create(setOf("com.example.pay"), at = 42)
    }

    private fun changed(file: ByteArray, change: JSONObject.() -> Unit) =
        JSONObject(file.decodeToString()).let { json ->
            // Keeps the marker first, as in a real file.
            val marker = json.remove("tracksssBackup")
            json.change()
            val rest = json.toString().removePrefix("{")
            "{\"tracksssBackup\":$marker,$rest".toByteArray()
        }

    private fun JSONObject.row(table: String): JSONObject = getJSONObject("tables").getJSONArray(table).getJSONObject(0)

    @Test
    fun `everything comes back on a new phone`() = runTest {
        val file = backup()
        val new = Phone()
        new.restore(file)
        assertEquals(6, new.items().size)
        assertEquals(old.items(), new.items())
        assertEquals(old.balances(), new.balances())
        assertEquals(old.db.merchants().all(), new.db.merchants().all())
        assertEquals(listOf(OwnCategory("Office \"lunch\"")), new.payments.categories.first())
        assertEquals(old.db.alerts().all().map { it.copy(smsId = null) }, new.db.alerts().all())
        val summary = new.store.read(file.inputStream())
        assertEquals(
            listOf(6, 42L, setOf("com.example.pay")),
            summary.let {
                listOf(it.paymentCount, it.createdAt, it.allowedApps)
            }
        )
    }

    @Test
    fun aliasesAndSplitRepaymentsSurviveRestore() = runTest {
        old.fill()
        val person = old.loans.people.first().single { it.name == "Priya" }
        val bill = old.items().first { it.isSplit }
        old.loans.addAlias(person.id, "Test Sender")
        assertTrue(old.loans.settleCash(person.id, bill.id, Money(500), 1_767_700_000_002))
        val new = Phone()
        new.restore(old.store.create(emptySet(), 42))
        assertEquals(old.db.loans().aliases(), new.db.loans().aliases())
        assertEquals(old.balances(), new.balances())
        assertEquals(bill.id, new.db.loans().entries().single { it.settlesPaymentId != null }.settlesPaymentId)
    }

    @Test
    fun `a restore replaces what was there`() = runTest {
        val file = backup()
        val new = Phone()
        new.payments.process(
            listOf(inbox[0], sms(9, "Rs.7.00 debited from A/c XX9 to OTHER. Ref 000000000009")),
            PaymentOrigin.IMPORT
        )
        new.restore(file)
        assertEquals(old.items(), new.items())
        new.restore(file)
        assertEquals(old.items(), new.items())
    }

    @Test
    fun `reading the inbox afterwards adds nothing, whatever numbers the new phone gives its messages`() = runTest {
        val file = backup()
        for (shift in listOf(0L, 1L, 100L)) {
            val new = Phone()
            new.restore(file)
            val again = inbox.map { it.copy(smsId = it.smsId!! + shift) }
            assertEquals(emptyList(), new.payments.process(again, PaymentOrigin.IMPORT))
            assertEquals(emptyList(), new.payments.process(again, PaymentOrigin.IMPORT))
            assertEquals(old.items(), new.items())
        }
    }

    @Test
    fun `payments missing from the backup are found again`() = runTest {
        val file = backup()
        val new = Phone()
        new.restore(file)
        val later = sms(6, "Rs.75.00 debited from A/c XX1234 to METRO. Ref 000000000006")
        assertEquals(1, new.payments.process(inbox + later, PaymentOrigin.IMPORT).size)
    }

    @Test
    fun `a file from an older version still works`() = runTest {
        val file = changed(backup()) {
            put("databaseVersion", 1)
            val tables = getJSONObject("tables")
            listOf("merchant", "person", "person_alias", "ledger_entry").forEach(tables::remove)
            val payments = tables.getJSONArray("payment")
            for (i in 0 until payments.length()) {
                listOf("category", "inCash", "notARepayment").forEach(payments.getJSONObject(i)::remove)
            }
        }
        val new = Phone()
        new.restore(file)
        assertEquals(old.items().map { it.id to it.payment.amount }, new.items().map { it.id to it.payment.amount })
        assertTrue(new.items().none { it.payment.inCash })
    }

    @Test
    fun `a file from before own categories still works`() = runTest {
        val file = changed(backup()) {
            put("databaseVersion", 3)
            getJSONObject("tables").remove("own_category")
            row("payment").put("category", "FOOD")
        }
        val new = Phone()
        new.restore(file)
        assertEquals(old.items().size, new.items().size)
        assertEquals(emptyList(), new.payments.categories.first())
    }

    @Test
    fun `a bad file is refused and changes nothing`() = runTest {
        val file = backup()
        val bad = mapOf(
            "empty" to ByteArray(0),
            "other file" to "Date,Amount\r\n1,2".toByteArray(),
            "other json" to "{\"a\":1}".toByteArray(),
            "binary" to ByteArray(2_000) { (it * 31).toByte() },
            "cut short" to file.copyOf(file.size - 1),
            "cut in the middle" to file.copyOf(file.size / 2),
            "missing table" to changed(file) { getJSONObject("tables").remove("ledger_entry") },
            "unknown table" to changed(file) { getJSONObject("tables").put("sqlite_master", org.json.JSONArray()) },
            "unknown column" to changed(file) { row("payment").put("x", 1) },
            "text as amount" to changed(file) { row("payment").put("amountPaise", "lots") },
            "part of a paisa" to changed(file) { row("payment").put("amountPaise", 10.5) },
            "no amount" to changed(file) { row("payment").remove("amountPaise") },
            "unknown kind" to changed(file) { row("payment").put("kind", "GIFT") },
            "unknown category" to changed(file) { row("payment").put("category", "PETS") },
            "category without a name" to changed(file) { row("payment").put("category", "own:") },
            "unknown alert status" to changed(file) { row("alert").put("status", "GONE") },
            "entry without its person" to changed(file) { row("ledger_entry").put("personId", 999) },
            "nested value" to changed(file) { row("payment").put("reference", JSONObject()) }
        )
        val phone = Phone()
        phone.payments.addCash(Money(100), "Keep me", null, 5)
        val before = phone.items()
        bad.forEach { (name, bytes) ->
            val error = assertFailsWith<BackupException>(name) { phone.restore(bytes) }
            assertEquals(BackupProblem.NOT_A_BACKUP, error.problem, name)
            assertEquals(before, phone.items(), name)
        }
    }

    @Test
    fun `a file from a newer version is refused with the reason`() = runTest {
        val newer = changed(backup()) { put("databaseVersion", 99) }
        val error = assertFailsWith<BackupException> { Phone().restore(newer) }
        assertEquals(BackupProblem.NEWER_APP, error.problem)
    }

    @Test
    fun `an empty app can be saved and restored`() = runTest {
        val new = Phone().apply { fill() }
        new.restore(old.store.create(emptySet(), 1))
        assertEquals(emptyList(), new.items())
        assertEquals(emptyMap(), new.balances())
    }

    @Test
    fun `no table is left out`() = runTest {
        val ownTables = setOf("android_metadata", "room_master_table", "sqlite_sequence")
        val all = buildSet {
            old.db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use {
                while (it.moveToNext()) add(it.getString(0))
            }
        }
        val saved = old.store.read(old.store.create(emptySet(), 1).inputStream()).tables.keys
        assertEquals(all - ownTables, saved)
    }
}
