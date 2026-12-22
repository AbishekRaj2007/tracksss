package app.tracksss.data

import androidx.room.withTransaction
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.ledger.BalanceChange
import app.tracksss.core.ledger.balanceOf
import app.tracksss.core.ledger.couldBeRepayment
import app.tracksss.core.ledger.customShares
import app.tracksss.core.ledger.mayBeSamePerson
import app.tracksss.core.ledger.owedAfter
import app.tracksss.core.ledger.owedSince
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

val PaymentKind.isLoan
    get() = this == PaymentKind.LENT || this == PaymentKind.BORROWED || this == PaymentKind.REPAYMENT

/**
 * @property balance positive when they owe the user, negative when the user owes them.
 * @property since when the current debt began, or null when nothing is owed.
 */
data class PersonBalance(
    val id: Long,
    val name: String,
    val balance: Money,
    val since: Long?,
    val lastEntryAt: Long?,
    val entryCount: Int = 0
)

/** A payment that looks like a repayment. It only becomes one when the user says so. */
data class RepaymentQuestion(val item: PaymentItem, val person: PersonBalance)

data class LoanEntry(val entry: LedgerEntryEntity, val item: PaymentItem)

/** Money lent to and borrowed from people. Each change is one database transaction. */
class LoanRepository(private val db: TracksssDatabase, payments: Flow<List<PaymentItem>>) {
    private val paymentDao = db.payments()
    private val loans = db.loans()

    /** Everyone the user has named, most recent first. Settled people stay, so their names can be picked again. */
    val people: Flow<List<PersonBalance>> =
        combine(loans.observePeople(), loans.observeEntries()) { people, entries ->
            val byPerson = entries.groupBy { it.personId }
            people
                .map { balance(it, byPerson[it.id].orEmpty()) }
                .sortedByDescending { it.lastEntryAt ?: 0 }
        }.flowOn(Dispatchers.Default)

    val entries: Flow<List<LoanEntry>> =
        combine(loans.observeEntries(), payments) { entries, items ->
            val byId = items.associateBy { it.id }
            entries
                .mapNotNull { entry -> byId[entry.paymentId]?.let { LoanEntry(entry, it) } }
                .sortedByDescending { it.entry.occurredAt }
        }.flowOn(Dispatchers.Default)

    val questions: Flow<List<RepaymentQuestion>> =
        combine(payments, people, loans.observeAliases()) { items, people, aliases ->
            val owing = people.filter { it.balance.paise != 0L }
            if (owing.isEmpty()) return@combine emptyList()
            val personByKey = aliases.associate { it.merchantKey to it.personId }
            items.mapNotNull { item -> question(item, owing, personByKey) }
        }.flowOn(Dispatchers.Default)

    private fun question(item: PaymentItem, owing: List<PersonBalance>, personByKey: Map<String, Long>) = item.payment
        .takeIf { item.kind == PaymentKind.NORMAL && item.entries.isEmpty() && it.origin != PaymentOrigin.MANUAL }
        ?.takeIf { !it.notARepayment && it.counterparty != null }
        ?.let { payment ->
            val knownId = personByKey[merchantKey(payment.counterparty)]
            val possible = owing.filter {
                couldBeRepayment(payment.direction, it.balance) && payment.occurredAt > (it.since ?: Long.MAX_VALUE)
            }
            possible.find { it.id == knownId }
                // A name already linked to someone is never matched to anyone else.
                ?: possible.takeIf { knownId == null }?.singleOrNull {
                    mayBeSamePerson(it.name, payment.counterparty) || mayBeSamePerson(it.name, item.name)
                }
        }?.let { RepaymentQuestion(item, it) }

    fun questionFor(paymentId: Long): Flow<RepaymentQuestion?> =
        questions.map { all -> all.find { it.item.id == paymentId } }

    /**
     * Marks a payment as lent, borrowed or repaid, replacing anything recorded for it before.
     * Returns the entry, or null when the payment no longer exists.
     */
    suspend fun record(paymentId: Long, kind: PaymentKind, personName: String, dueOn: Long? = null): Long? =
        db.withTransaction {
            val payment = paymentDao.get(paymentId) ?: return@withTransaction null
            requireMatching(kind, payment.direction)
            val person = findOrAdd(personName)
            loans.deleteEntriesOf(paymentId)
            paymentDao.update(payment.copy(kind = kind))
            learnName(payment.counterparty, person, kind)
            loans.insert(
                LedgerEntryEntity(
                    personId = person.id,
                    paymentId = paymentId,
                    amountPaise = owedAfter(payment.direction, payment.amount).paise,
                    occurredAt = payment.occurredAt,
                    dueOn = dueOn.takeIf { kind != PaymentKind.REPAYMENT }
                )
            )
        }

    /** A loan or repayment in cash, which no alert reports. */
    suspend fun recordCash(
        amount: Money,
        direction: Direction,
        kind: PaymentKind,
        personName: String,
        dueOn: Long?,
        at: Long
    ): Long? = db.withTransaction {
        val paymentId = paymentDao.insert(
            PaymentEntity(
                amountPaise = amount.paise,
                direction = direction,
                kind = kind,
                occurredAt = at,
                accountEnding = null,
                counterparty = findOrAdd(personName).name,
                reference = null,
                origin = PaymentOrigin.MANUAL,
                inCash = true
            )
        )
        record(paymentId, kind, personName, dueOn)
    }

    /**
     * Records what each person owes for a payment, replacing anything recorded for it before. The rest is the user's
     * own share. Returns false when the shares don't fit the payment, and then nothing changes.
     */
    suspend fun split(paymentId: Long, others: List<Pair<String, Money>>): Boolean = db.withTransaction {
        val payment = paymentDao.get(paymentId) ?: return@withTransaction false
        val fits =
            customShares(payment.amount, others.map { it.second }) != null && others.all { it.first.isNotBlank() }
        if (payment.direction != Direction.DEBIT || !fits) return@withTransaction false
        loans.deleteEntriesOf(paymentId)
        paymentDao.update(payment.copy(kind = PaymentKind.NORMAL))
        others.groupBy({ findOrAdd(it.first).id }, { it.second }).forEach { (personId, amounts) ->
            loans.insert(entry(payment, personId, owed = amounts.fold(Money(0), Money::plus)))
        }
        true
    }

    /** A bill someone else paid. Only the user's share is spending, and they owe that to the person who paid. */
    suspend fun recordFriendPaid(share: Money, personName: String, name: String, category: Category?, at: Long) =
        db.withTransaction {
            val payment = PaymentEntity(
                amountPaise = share.paise,
                direction = Direction.DEBIT,
                kind = PaymentKind.NORMAL,
                occurredAt = at,
                accountEnding = null,
                counterparty = name.trim().ifEmpty { null },
                reference = null,
                origin = PaymentOrigin.MANUAL,
                category = category
            )
            val saved = payment.copy(id = paymentDao.insert(payment))
            loans.insert(entry(saved, findOrAdd(personName).id, owed = Money(0) - share))
        }

    private fun entry(payment: PaymentEntity, personId: Long, owed: Money) = LedgerEntryEntity(
        personId = personId,
        paymentId = payment.id,
        amountPaise = owed.paise,
        occurredAt = payment.occurredAt
    )

    private fun requireMatching(kind: PaymentKind, direction: Direction) = require(
        when (kind) {
            PaymentKind.LENT -> direction == Direction.DEBIT
            PaymentKind.BORROWED -> direction == Direction.CREDIT
            else -> kind == PaymentKind.REPAYMENT
        }
    ) { "$kind does not fit $direction" }

    suspend fun notARepayment(paymentId: Long) = db.withTransaction {
        paymentDao.get(paymentId)?.let { paymentDao.update(it.copy(notARepayment = true)) }
    }

    /** Using a name that already exists joins the two people, for example after a typing mistake. */
    suspend fun renamePerson(personId: Long, name: String): Long = db.withTransaction {
        val newName = name.trim()
        val person = loans.person(personId) ?: return@withTransaction personId
        val existing = loans.personNamed(newName)
        when {
            newName.isEmpty() -> personId

            existing == null || existing.id == personId -> {
                loans.update(person.copy(name = newName))
                personId
            }

            else -> {
                loans.moveEntriesOfPerson(personId, existing.id)
                loans.moveAliases(personId, existing.id)
                loans.deletePerson(personId)
                existing.id
            }
        }
    }

    /** The person to remind the user about, or null when that debt has been settled or removed since. */
    suspend fun stillOwed(entryId: Long): PersonBalance? = db.withTransaction {
        val entry = loans.entry(entryId) ?: return@withTransaction null
        val person = loans.person(entry.personId) ?: return@withTransaction null
        balance(person, loans.entriesFor(person.id))
            .takeIf { it.balance.paise != 0L && (it.balance.paise > 0) == (entry.amountPaise > 0) }
    }

    /** Entries with a due date on or after this day, whether or not they are settled by then. */
    suspend fun dueFrom(day: Long): List<LedgerEntryEntity> = loans.entriesDueFrom(day)

    private suspend fun findOrAdd(name: String): PersonEntity {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty())
        return loans.personNamed(trimmed) ?: PersonEntity(name = trimmed).let { it.copy(id = loans.insert(it)) }
    }

    /**
     * Remembers whose name appeared in the alert. Lending can also mean paying a shop for someone, so a different name
     * is only trusted for a repayment.
     */
    private suspend fun learnName(counterparty: String?, person: PersonEntity, kind: PaymentKind) {
        val key = merchantKey(counterparty) ?: return
        if (kind == PaymentKind.REPAYMENT || mayBeSamePerson(person.name, counterparty)) {
            loans.save(PersonAliasEntity(key, person.id))
        }
    }

    private fun balance(person: PersonEntity, entries: List<LedgerEntryEntity>): PersonBalance {
        val changes = entries.map { BalanceChange(Money(it.amountPaise), it.occurredAt) }
        return PersonBalance(
            id = person.id,
            name = person.name,
            balance = balanceOf(changes),
            since = owedSince(changes),
            lastEntryAt = entries.maxOfOrNull { it.occurredAt },
            entryCount = entries.size
        )
    }
}
