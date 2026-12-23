package app.tracksss.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.OwnCategory
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The database can't be downloaded again, so an update must never lose anything in it. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Builds the database exactly as that version of the app would have. */
    private fun createOld(version: Int, fill: (SQLiteDatabase) -> Unit) {
        val file = app.getDatabasePath(NAME).apply { parentFile!!.mkdirs() }
        val folder = File(System.getProperty("schemas")!!, TracksssDatabase::class.java.name)
        val schema = JSONObject(File(folder, "$version.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: JSONArray()
                for (j in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            fill(db)
            db.version = version
        }
    }

    @Test
    fun `version 1 keeps its payments and alerts`() = runTest {
        createOld(1) {
            it.execSQL(
                "INSERT INTO payment (id, amountPaise, direction, kind, occurredAt, counterparty, origin) " +
                    "VALUES (7, 32000, 'DEBIT', 'NORMAL', 1000, 'SWIGGY', 'IMPORT')"
            )
            it.execSQL(
                "INSERT INTO alert (source, sender, body, receivedAt, seenLive, status, paymentId) " +
                    "VALUES ('SMS', 'VM-TESTBK', 'made up', 1000, 0, 'PAYMENT', 7)"
            )
        }
        val db = Room.databaseBuilder(app, TracksssDatabase::class.java, NAME).build()
        val repository = PaymentRepository(db)
        val payment = repository.payments.first().single()
        assertEquals(7, payment.id)
        assertEquals(32_000, payment.payment.amountPaise)
        assertEquals(false, payment.payment.inCash)
        assertEquals("made up", repository.alertsFor(7).first().single().body)
        db.close()
    }

    @Test
    fun `version 2 keeps what the user said about merchants`() = runTest {
        createOld(2) {
            it.execSQL(
                "INSERT INTO payment (id, amountPaise, direction, kind, occurredAt, counterparty, origin, inCash) " +
                    "VALUES (7, 32000, 'DEBIT', 'NORMAL', 1000, 'CORNER SHOP', 'IMPORT', 1)"
            )
            it.execSQL("INSERT INTO merchant VALUES ('CORNER SHOP', 'Corner', 'RENT', 0)")
        }
        val db = Room.databaseBuilder(app, TracksssDatabase::class.java, NAME).build()
        val item = PaymentRepository(db).payments.first().single()
        assertEquals("Corner", item.name)
        assertEquals(BuiltInCategory.RENT, item.category)
        assertEquals(true, item.payment.inCash)
        db.close()
    }

    @Test
    fun `version 3 keeps its categories and can add new ones`() = runTest {
        createOld(3) {
            it.execSQL(
                "INSERT INTO payment (id, amountPaise, direction, kind, occurredAt, counterparty, origin, category) " +
                    "VALUES (7, 32000, 'DEBIT', 'NORMAL', 1000, 'CORNER SHOP', 'IMPORT', 'PERSONAL_CARE')"
            )
            it.execSQL("INSERT INTO merchant VALUES ('CORNER SHOP', 'Corner', 'RENT', 0)")
        }
        val db = Room.databaseBuilder(app, TracksssDatabase::class.java, NAME).build()
        val repository = PaymentRepository(db)
        assertEquals(BuiltInCategory.PERSONAL_CARE, repository.payments.first().single().category)
        repository.setCategory(7, OwnCategory("Friend"), forEveryPayment = true)
        assertEquals(OwnCategory("Friend"), repository.payments.first().single().category)
        db.close()
    }

    @Test
    fun versionFourKeepsAliasesAndDefaultsToConfirmation() = runTest {
        createOld(4) {
            it.execSQL("INSERT INTO person (id, name) VALUES (1, 'Anand')")
            it.execSQL("INSERT INTO person_alias (merchantKey, personId) VALUES ('DEV ANAND', 1)")
            it.execSQL(
                "INSERT INTO payment (id, amountPaise, direction, kind, occurredAt, origin) " +
                    "VALUES (7, 4000, 'DEBIT', 'LENT', 1000, 'IMPORT')"
            )
            it.execSQL("INSERT INTO ledger_entry (personId,paymentId,amountPaise,occurredAt) VALUES (1,7,4000,1000)")
        }
        val db = Room.databaseBuilder(app, TracksssDatabase::class.java, NAME).build()
        assertEquals(PersonAliasEntity("DEV ANAND", 1), db.loans().aliases().single())
        val entry = db.loans().entries().single()
        assertEquals(4000L, entry.amountPaise)
        assertEquals(null, entry.settlesPaymentId)
        db.close()
    }

    @Test
    fun versionFiveAddsEmptyVoiceQueueWithoutChangingPeople() = runTest {
        createOld(5) { it.execSQL("INSERT INTO person (id, name) VALUES (1, 'Mira')") }
        val db = Room.databaseBuilder(app, TracksssDatabase::class.java, NAME).build()
        assertEquals("Mira", db.loans().people().single().name)
        assertEquals(emptyList(), db.pendingVoice().all())
        db.close()
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
