package app.tracksss.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.core.parse.ReviewReason

enum class PaymentOrigin { AUTOMATIC, IMPORT, MANUAL }

enum class AlertStatus { PAYMENT, REVIEW, DISMISSED }

/** One movement of money. Called "payment" because "transaction" is a reserved word in SQL. */
@Entity(tableName = "payment", indices = [Index("occurredAt"), Index("amountPaise", "direction")])
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountPaise: Long,
    val direction: Direction,
    val kind: PaymentKind,
    val occurredAt: Long,
    val accountEnding: String?,
    val counterparty: String?,
    val reference: String?,
    val origin: PaymentOrigin,
    /** Set while the user still has to say whether this is the same payment as another one. */
    @ColumnInfo(index = true) val possibleDuplicateOf: Long? = null,
    /** Set only when the user chose a category for this payment alone. See [MerchantEntity.category]. */
    val category: Category? = null,
    /** Entered by hand because it was paid in cash. */
    @ColumnInfo(defaultValue = "0") val inCash: Boolean = false,
    /** The user said this is not a repayment, so don't ask again. */
    @ColumnInfo(defaultValue = "0") val notARepayment: Boolean = false
) {
    val amount get() = Money(amountPaise)
}

/** A message that described a payment, or might have. Ignored messages are never stored. */
@Entity(
    tableName = "alert",
    foreignKeys = [
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("paymentId"), Index("smsId"), Index("receivedAt"), Index("status")]
)
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: AlertSource,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val sentAt: Long?,
    /** Row in the phone's SMS inbox, once that row has been matched to this alert. */
    val smsId: Long?,
    /** Whether this alert was also delivered to the app as it arrived. */
    val seenLive: Boolean,
    val status: AlertStatus,
    val reviewReason: ReviewReason?,
    val paymentId: Long?
)

/** What the user has said about a merchant or person. Applies to every payment with the same key. */
@Entity(tableName = "merchant")
data class MerchantEntity(
    /** From [app.tracksss.core.categorise.merchantKey]. */
    @PrimaryKey val merchantKey: String,
    val name: String? = null,
    val category: Category? = null,
    /** Payments to and from this name are transfers between the user's own accounts. */
    val ownAccount: Boolean = false
)

/** A category the user added. Payments and merchants hold its name, so a rename changes them too. */
@Entity(tableName = "own_category")
data class OwnCategoryEntity(
    @PrimaryKey
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val name: String
)

@Entity(tableName = "person")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String
)

/** A name in alerts that belongs to a person, learned when the user links a payment to them. */
@Entity(
    tableName = "person_alias",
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
data class PersonAliasEntity(
    /** Full normalised identity. Older rows used merchantKey and have no label. */
    @PrimaryKey val merchantKey: String,
    val personId: Long,
    val label: String? = null,
    /** Opt-in applies only to exact incoming matches received after this time. */
    val trustedSince: Long? = null,
    @ColumnInfo(defaultValue = "0") val voiceOnly: Boolean = false
)

/**
 * One change to what a person owes. A balance is always the sum of these and is never stored.
 * Every entry belongs to a payment, which may be a cash one, and disappears with it.
 */
@Entity(
    tableName = "ledger_entry",
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["personId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("personId"), Index("paymentId")]
)
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val paymentId: Long,
    /** Positive when they owe the user more, negative when they owe less. */
    val amountPaise: Long,
    val occurredAt: Long,
    /** The day it should be paid back, as days since 1970, so it stays the same day in every time zone. */
    val dueOn: Long? = null,
    /** Selected split, if any. If removed, the repayment still counts against this person. */
    val settlesPaymentId: Long? = null
)
