package app.tracksss.ingest

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.data.PaymentRepository
import app.tracksss.data.TracksssDatabase
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class InboxScannerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(app, TracksssDatabase::class.java).build()
    private val repository = PaymentRepository(db)
    private val inbox = FakeInbox()
    private var lastScan: Long? = null
    private val scanner =
        InboxScanner(app, repository, { lastScan }, { lastScan = it }, now = { NOW })

    @Before
    fun setUp() {
        ShadowContentResolver.registerProviderInternal("sms", inbox)
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        repeat(450) {
            inbox.add(it + 1L, NOW - it * 3_600_000L, "Rs.${it + 1} debited from A/c XX1234. Ref ${100_000 + it}")
        }
    }

    @After
    fun close() = db.close()

    @Test
    fun `imports everything once and remembers when`() = runTest {
        scanner.scan()
        assertEquals(450, repository.payments.first().size)
        assertEquals(NOW, lastScan)
        assertNull(scanner.progress.value)
        scanner.scan()
        assertEquals(450, repository.payments.first().size)
    }

    @Test
    fun `later scans pick up what was missed`() = runTest {
        scanner.scan()
        inbox.add(451, NOW - 3_600_000L, "Rs.9999 credited to A/c XX1234 from RAVI. Ref 999999")
        scanner.scan()
        assertEquals(451, repository.payments.first().size)
    }

    @Test
    fun `does nothing without permission, and imports in full once allowed`() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        scanner.scan()
        assertNull(lastScan)
        assertEquals(0, repository.payments.first().size)
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        scanner.scan()
        assertEquals(450, repository.payments.first().size)
    }

    private companion object {
        const val NOW = 1_767_600_000_000L
    }

    private class FakeInbox : ContentProvider() {
        private val rows = mutableListOf<Array<Any?>>()

        fun add(id: Long, date: Long, body: String) = rows.add(arrayOf(id, "VM-TESTBK", body, date, 0L))

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<String>?,
            selection: String?,
            selectionArgs: Array<String>?,
            sortOrder: String?
        ): Cursor {
            assertEquals(listOf("_id", "address", "body", "date", "date_sent"), projection!!.toList())
            val since = selectionArgs!!.single().toLong()
            return MatrixCursor(projection).apply { rows.filter { it[3] as Long >= since }.forEach(::addRow) }
        }

        override fun getType(uri: Uri) = null

        override fun insert(uri: Uri, values: ContentValues?) = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
    }
}
