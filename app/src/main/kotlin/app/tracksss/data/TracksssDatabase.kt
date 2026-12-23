package app.tracksss.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import app.tracksss.core.categorise.Category
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.Direction
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        PaymentEntity::class,
        AlertEntity::class,
        MerchantEntity::class,
        PersonEntity::class,
        PersonAliasEntity::class,
        LedgerEntryEntity::class,
        OwnCategoryEntity::class,
        PendingShare::class,
        FriendGroupMember::class
    ],
    version = 8,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8)
    ]
)
@TypeConverters(CategoryConverter::class)
abstract class TracksssDatabase : RoomDatabase() {
    abstract fun payments(): PaymentDao

    abstract fun alerts(): AlertDao

    abstract fun merchants(): MerchantDao

    abstract fun friendGroups(): FriendGroupDao

    abstract fun pendingVoice(): PendingVoiceDao

    abstract fun loans(): LoanDao

    abstract fun ownCategories(): OwnCategoryDao
}

class CategoryConverter {
    @TypeConverter
    fun toText(category: Category?): String? = category?.stored

    @TypeConverter
    fun toCategory(text: String?): Category? = text?.let(Category::of)
}

@Dao
interface PaymentDao {
    @Insert
    suspend fun insert(payment: PaymentEntity): Long

    @Update
    suspend fun update(payment: PaymentEntity)

    /** @param new null to go back to the category worked out from the name. */
    @Query("UPDATE payment SET category = :new WHERE category = :old")
    suspend fun replaceCategory(old: Category, new: Category?)

    @Query("DELETE FROM payment WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM payment WHERE id = :id")
    suspend fun get(id: Long): PaymentEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM payment WHERE possibleDuplicateOf = :id)")
    suspend fun hasDuplicate(id: Long): Boolean

    @Query("SELECT * FROM payment")
    suspend fun all(): List<PaymentEntity>

    @Query("SELECT * FROM payment ORDER BY occurredAt DESC, id DESC")
    fun observeAll(): Flow<List<PaymentEntity>>

    @Query(
        "SELECT * FROM payment WHERE amountPaise = :amountPaise AND direction = :direction " +
            "AND origin != 'MANUAL' AND occurredAt BETWEEN :from AND :to"
    )
    suspend fun similar(amountPaise: Long, direction: Direction, from: Long, to: Long): List<PaymentEntity>

    @Query("UPDATE payment SET possibleDuplicateOf = :newId WHERE possibleDuplicateOf = :oldId AND id IS NOT :newId")
    suspend fun repointDuplicates(oldId: Long, newId: Long?)
}

@Dao
interface AlertDao {
    @Insert
    suspend fun insert(alert: AlertEntity): Long

    @Update
    suspend fun update(alert: AlertEntity)

    @Query("SELECT * FROM alert")
    suspend fun all(): List<AlertEntity>

    @Query("SELECT * FROM alert WHERE id = :id")
    suspend fun get(id: Long): AlertEntity?

    @Query("SELECT * FROM alert WHERE smsId = :smsId")
    suspend fun bySmsId(smsId: Long): AlertEntity?

    @Query("SELECT * FROM alert WHERE source = :source AND sender = :sender AND body = :body")
    suspend fun sameText(source: AlertSource, sender: String, body: String): List<AlertEntity>

    @Query("SELECT * FROM alert WHERE paymentId = :paymentId ORDER BY receivedAt, id")
    suspend fun forPayment(paymentId: Long): List<AlertEntity>

    @Query("SELECT * FROM alert WHERE paymentId = :paymentId ORDER BY receivedAt, id")
    fun observeForPayment(paymentId: Long): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alert WHERE status = 'REVIEW' ORDER BY receivedAt DESC, id DESC")
    fun observeForReview(): Flow<List<AlertEntity>>
}

@Dao
interface MerchantDao {
    @Upsert
    suspend fun save(merchant: MerchantEntity)

    @Query("SELECT * FROM merchant WHERE merchantKey = :key")
    suspend fun get(key: String): MerchantEntity?

    @Query("UPDATE merchant SET category = :new WHERE category = :old")
    suspend fun replaceCategory(old: Category, new: Category?)

    @Query("SELECT * FROM merchant")
    suspend fun all(): List<MerchantEntity>

    @Query("SELECT * FROM merchant")
    fun observeAll(): Flow<List<MerchantEntity>>
}

@Dao
interface OwnCategoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: OwnCategoryEntity)

    /** Finds it however it is capitalised. */
    @Query("SELECT * FROM own_category WHERE name = :name")
    suspend fun named(name: String): OwnCategoryEntity?

    @Query("DELETE FROM own_category WHERE name = :name")
    suspend fun delete(name: String)

    @Query("SELECT * FROM own_category ORDER BY name")
    fun observeAll(): Flow<List<OwnCategoryEntity>>
}

@Dao
interface LoanDao {
    @Insert
    suspend fun insert(person: PersonEntity): Long

    @Update
    suspend fun update(person: PersonEntity)

    @Query("DELETE FROM person WHERE id = :id")
    suspend fun deletePerson(id: Long)

    @Query("SELECT * FROM person WHERE id = :id")
    suspend fun person(id: Long): PersonEntity?

    @Query("SELECT * FROM person WHERE name = :name COLLATE NOCASE")
    suspend fun personNamed(name: String): PersonEntity?

    @Query("SELECT * FROM person")
    fun observePeople(): Flow<List<PersonEntity>>

    @Upsert
    suspend fun save(alias: PersonAliasEntity)

    @Query("SELECT * FROM person_alias")
    fun observeAliases(): Flow<List<PersonAliasEntity>>

    @Query("SELECT * FROM person_alias WHERE merchantKey = :key")
    suspend fun alias(key: String): PersonAliasEntity?

    @Query("DELETE FROM person_alias WHERE merchantKey = :key AND personId = :personId")
    suspend fun unlink(personId: Long, key: String)

    @Query("SELECT * FROM person")
    suspend fun people(): List<PersonEntity>

    @Query("SELECT * FROM person_alias")
    suspend fun aliases(): List<PersonAliasEntity>

    @Query("UPDATE ledger_entry SET settlesPaymentId = :newId WHERE settlesPaymentId = :oldId")
    suspend fun moveSettlements(oldId: Long, newId: Long)

    @Query("UPDATE person_alias SET personId = :newId WHERE personId = :oldId")
    suspend fun moveAliases(oldId: Long, newId: Long)

    @Insert
    suspend fun insert(entry: LedgerEntryEntity): Long

    @Query("SELECT * FROM ledger_entry WHERE id = :id")
    suspend fun entry(id: Long): LedgerEntryEntity?

    @Query("SELECT * FROM ledger_entry WHERE personId = :personId")
    suspend fun entriesFor(personId: Long): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entry WHERE dueOn >= :day")
    suspend fun entriesDueFrom(day: Long): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entry")
    suspend fun entries(): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entry")
    fun observeEntries(): Flow<List<LedgerEntryEntity>>

    @Query("DELETE FROM ledger_entry WHERE paymentId = :paymentId")
    suspend fun deleteEntriesOf(paymentId: Long)

    @Query("SELECT COUNT(*) FROM ledger_entry WHERE paymentId = :paymentId")
    suspend fun countEntriesOf(paymentId: Long): Int

    @Query("UPDATE ledger_entry SET paymentId = :newId WHERE paymentId = :oldId")
    suspend fun moveEntriesOfPayment(oldId: Long, newId: Long)

    @Query("UPDATE ledger_entry SET personId = :newId WHERE personId = :oldId")
    suspend fun moveEntriesOfPerson(oldId: Long, newId: Long)
}
