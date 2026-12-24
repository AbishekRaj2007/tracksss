package app.tracksss.backup

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import app.tracksss.data.TracksssDatabase
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

enum class BackupProblem { NOT_A_BACKUP, NEWER_APP }

class BackupException(val problem: BackupProblem, cause: Throwable? = null) : Exception(problem.name, cause)

private typealias Row = Map<String, Any?>

/** Everything in a backup file. Each row holds whole numbers, text and nulls, by column name. */
class Backup(
    val createdAt: Long,
    val databaseVersion: Int,
    val allowedApps: Set<String>,
    val tables: Map<String, List<Row>>
) {
    val paymentCount get() = tables["payment"].orEmpty().size
}

/**
 * Saves the whole database as one JSON file and puts it back.
 *
 * Rows are copied by column name instead of through the entity classes, so a file from an older version of the app
 * still works: columns added since then get their default value from the database.
 */
class BackupStore(private val db: TracksssDatabase) {
    private val sql get() = db.openHelper.writableDatabase

    suspend fun create(allowedApps: Set<String>, at: Long): ByteArray {
        val bytes = ByteArrayOutputStream()
        JsonWriter(bytes.writer()).use { json ->
            json.beginObject()
            json.name(FORMAT).value(FORMAT_VERSION)
            json.name(CREATED).value(at)
            json.name(APPS).beginArray()
            allowedApps.sorted().forEach(json::value)
            json.endArray()
            // One transaction, so a payment that arrives meanwhile is either complete in the file or not in it.
            db.withTransaction {
                json.name(DATABASE).value(sql.version)
                json.name(TABLES).beginObject()
                tables.forEach { table ->
                    json.name(table).beginArray()
                    sql.query("SELECT * FROM $table").use { while (it.moveToNext()) json.row(it) }
                    json.endArray()
                }
                json.endObject()
            }
            json.endObject()
        }
        return bytes.toByteArray()
    }

    /** Keep raw alerts, bank references and account endings on the phone. */
    suspend fun dashboardSnapshot(at: Long): ByteArray = db.withTransaction {
        val output = ByteArrayOutputStream()
        JsonWriter(output.writer()).use { json ->
            json.beginObject()
            json.name(FORMAT).value(FORMAT_VERSION)
            json.name(CREATED).value(at)
            json.name(DATABASE).value(sql.version)
            json.name(TABLES).beginObject()
            dashboardColumns.forEach { (table, columns) ->
                json.name(table).beginArray()
                sql.query("SELECT $columns FROM $table ORDER BY 1").use { rows ->
                    while (rows.moveToNext()) json.row(rows)
                }
                json.endArray()
            }
            json.endObject()
            json.endObject()
        }
        output.toByteArray()
    }

    private fun JsonWriter.row(cursor: Cursor) {
        beginObject()
        for (i in 0 until cursor.columnCount) {
            name(cursor.getColumnName(i))
            when (cursor.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> nullValue()
                Cursor.FIELD_TYPE_INTEGER -> value(cursor.getLong(i))
                Cursor.FIELD_TYPE_STRING -> value(cursor.getString(i))
                else -> error("Unexpected type in ${cursor.getColumnName(i)}")
            }
        }
        endObject()
    }

    /** Reads a file without changing anything. Throws [BackupException] when it isn't a backup this app can use. */
    fun read(input: InputStream): Backup = refusingBadFiles {
        JsonReader(input.reader()).use { json ->
            var createdAt: Long? = null
            var version: Int? = null
            var apps = emptySet<String>()
            var rows: Map<String, List<Row>>? = null
            json.beginObject()
            // The marker comes first, so any other file is refused before it is read.
            if (json.nextName() != FORMAT) throw BackupException(BackupProblem.NOT_A_BACKUP)
            if (json.nextInt() > FORMAT_VERSION) throw BackupException(BackupProblem.NEWER_APP)
            while (json.hasNext()) {
                when (json.nextName()) {
                    CREATED -> createdAt = json.nextLong()

                    DATABASE -> {
                        version = json.nextInt()
                        if (version > sql.version) throw BackupException(BackupProblem.NEWER_APP)
                    }

                    APPS -> apps = json.list { nextString() }.toSet()

                    TABLES -> rows = json.map { list { map { value() } } }

                    else -> json.skipValue()
                }
            }
            json.endObject()
            if (createdAt == null || version == null || version < 1 || rows == null || "payment" !in rows) {
                throw BackupException(BackupProblem.NOT_A_BACKUP)
            }
            // A table may be missing only when the app that wrote the file didn't have it yet.
            if (version == sql.version && !rows.keys.containsAll(tables)) {
                throw BackupException(BackupProblem.NOT_A_BACKUP)
            }
            Backup(createdAt, version, apps, rows)
        }
    }

    private fun <T> JsonReader.list(item: JsonReader.() -> T): List<T> {
        beginArray()
        return buildList { while (hasNext()) add(item()) }.also { endArray() }
    }

    private fun <T> JsonReader.map(item: JsonReader.() -> T): Map<String, T> {
        beginObject()
        return buildMap { while (hasNext()) put(nextName(), item()) }.also { endObject() }
    }

    private fun JsonReader.value(): Any? = when (peek()) {
        JsonToken.NULL -> null.also { nextNull() }
        JsonToken.NUMBER -> nextLong()
        else -> nextString()
    }

    /** Replaces everything with the backup. If any part of it doesn't fit, nothing changes. */
    suspend fun restore(backup: Backup) = refusingBadFiles {
        db.withTransaction {
            if (!tables.containsAll(backup.tables.keys)) throw BackupException(BackupProblem.NOT_A_BACKUP)
            tables.reversed().forEach { sql.execSQL("DELETE FROM $it") }
            tables.forEach { table ->
                val types = columnTypes(sql, table)
                backup.tables[table].orEmpty().forEach { row ->
                    sql.insert(table, SQLiteDatabase.CONFLICT_ABORT, contentValues(row, types))
                }
            }
            // These numbers belong to the inbox of the phone that made the backup. Without them, the next scan pairs
            // each message with its alert again by text and time, so nothing is counted twice.
            sql.execSQL("UPDATE alert SET smsId = NULL")
            // Reading every row back proves that the app can use them, while it is still possible to undo.
            db.payments().all()
            db.alerts().all()
            db.merchants().all()
        }
    }

    private fun columnTypes(sql: SupportSQLiteDatabase, table: String): Map<String, String> = buildMap {
        sql.query("PRAGMA table_info($table)").use {
            while (it.moveToNext()) put(it.getString(it.getColumnIndexOrThrow("name")), it.getString(2))
        }
    }

    private fun contentValues(row: Row, types: Map<String, String>) = ContentValues().apply {
        row.forEach { (column, value) ->
            val type = types[column]
            when {
                value == null && type != null -> putNull(column)
                value is Long && type == "INTEGER" -> put(column, value)
                value is String && type == "TEXT" -> put(column, value)
                else -> throw BackupException(BackupProblem.NOT_A_BACKUP)
            }
        }
    }

    private inline fun <T> refusingBadFiles(action: () -> T): T = try {
        action()
    } catch (e: IOException) {
        throw BackupException(BackupProblem.NOT_A_BACKUP, e)
    } catch (e: SQLiteException) {
        throw BackupException(BackupProblem.NOT_A_BACKUP, e)
    } catch (e: IllegalStateException) {
        throw e as? java.util.concurrent.CancellationException ?: BackupException(BackupProblem.NOT_A_BACKUP, e)
    } catch (e: IllegalArgumentException) {
        throw BackupException(BackupProblem.NOT_A_BACKUP, e)
    }

    private companion object {
        const val FORMAT = "tracksssBackup"
        const val FORMAT_VERSION = 1L
        const val CREATED = "createdAt"
        const val DATABASE = "databaseVersion"
        const val APPS = "allowedApps"
        const val TABLES = "tables"

        /** A table comes after the ones it refers to. */
        val dashboardColumns = linkedMapOf(
            "payment" to
                "id, amountPaise, direction, kind, occurredAt, counterparty, category, inCash, possibleDuplicateOf",
            "person" to "id, name",
            "ledger_entry" to "id, personId, paymentId, amountPaise, occurredAt",
            "merchant" to "merchantKey, name, category, ownAccount"
        )

        val tables = listOf(
            "payment",
            "alert",
            "merchant",
            "person",
            "person_alias",
            "ledger_entry",
            "own_category",
            "pending_voice",
            "friend_group"
        )
    }
}
