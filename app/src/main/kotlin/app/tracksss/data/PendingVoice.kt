package app.tracksss.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query
import app.tracksss.core.Money
import kotlinx.coroutines.flow.Flow

/** Only confirmed shares are retained. No transcript or audio is stored. */
@Entity(tableName = "pending_voice", primaryKeys = ["splitId", "position"])
data class PendingShare(
    val splitId: String,
    val position: Int,
    val createdAt: Long,
    val totalPaise: Long,
    val name: String,
    val personId: Long?,
    val amountPaise: Long
)

class PendingVoice(val rows: List<PendingShare>) {
    val id = rows.first().splitId
    val createdAt = rows.first().createdAt
    val total = Money(rows.first().totalPaise)
    val shares = rows.map { it.name to Money(it.amountPaise) }
    val people = rows.mapNotNull { row -> row.personId?.let { row.name to it } }.toMap()
}

@Dao
interface PendingVoiceDao {
    @Insert
    suspend fun insert(rows: List<PendingShare>)

    @Query("SELECT * FROM pending_voice ORDER BY createdAt DESC, position")
    fun observe(): Flow<List<PendingShare>>

    @Query("SELECT * FROM pending_voice ORDER BY position")
    suspend fun all(): List<PendingShare>

    @Query("DELETE FROM pending_voice WHERE splitId = :id")
    suspend fun delete(id: String): Int
}

internal fun List<PendingShare>.drafts() = groupBy { it.splitId }.values.map(::PendingVoice)
