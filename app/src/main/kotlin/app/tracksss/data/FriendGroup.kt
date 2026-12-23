package app.tracksss.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "friend_group",
    primaryKeys = ["groupId", "personId"],
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["personId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("personId")]
)
data class FriendGroupMember(val groupId: String, val name: String, val personId: Long)

data class FriendGroup(val id: String, val name: String, val memberIds: List<Long>)

@Dao
interface FriendGroupDao {
    @Query("SELECT * FROM friend_group ORDER BY name COLLATE NOCASE, personId")
    fun observe(): Flow<List<FriendGroupMember>>

    @Query("SELECT * FROM friend_group")
    suspend fun all(): List<FriendGroupMember>

    @Insert
    suspend fun insert(members: List<FriendGroupMember>)

    @Query("DELETE FROM friend_group WHERE groupId = :id")
    suspend fun delete(id: String): Int

    @Query("UPDATE OR IGNORE friend_group SET personId = :newId WHERE personId = :oldId")
    suspend fun mergePerson(oldId: Long, newId: Long)
}
