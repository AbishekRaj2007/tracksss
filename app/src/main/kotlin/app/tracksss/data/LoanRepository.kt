package app.tracksss.data

import androidx.room.withTransaction
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.ledger.BalanceChange
import app.tracksss.core.ledger.balanceOf
import app.tracksss.core.ledger.customShares
import app.tracksss.core.ledger.mayBeSamePerson
import app.tracksss.core.ledger.owedAfter
import app.tracksss.core.ledger.owedSince
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    private val groups = db.friendGroups()
    val friendGroups = groups.observe().map { members ->
        members.groupBy { it.groupId }.map { (id, rows) ->
            FriendGroup(id, rows.first().name, rows.map { it.personId })
        }
    }

    suspend fun saveGroup(id: String?, label: String, members: List<Long>): Boolean = db.withTransaction {
        val name = label.trim().replace(Regex("""\s+"""), " ")
        val key = identityKey(name) ?: return@withTransaction false
        val existing = groups.all()
        if (name.length > 60 || name.any { !it.isLetter() && it !in " '-" }) return@withTransaction false
        if (members.toSet().size !in 1..30 || members.any { loans.person(it) == null }) return@withTransaction false
        if (loans.people().any { identityKey(it.name) == key } || loans.alias(key) != null) return@withTransaction false
        if (existing.any { it.groupId != id && identityKey(it.name) == key }) return@withTransaction false
        if (id != null && existing.none { it.groupId == id }) return@withTransaction false
        val groupId = id ?: java.util.UUID.randomUUID().toString()
        groups.delete(groupId)
        groups.insert(members.distinct().map { FriendGroupMember(groupId, name, it) })
        true
    }

    suspend fun deleteGroup(id: String) {
        groups.delete(id)
    }

    private val pending = db.pendingVoice()
    val pendingSplits = pending.observe().map { it.drafts() }

    suspend fun discardPending(id: String) = pending.delete(id)

    /** Also check for a payment that arrived between the preview and confirmation. */
    suspend fun queueVoice(
        total: Money,
        shares: List<Pair<String, Money>>,
        owners: Map<String, Long>,
        opened: Long
    ): Boolean = db.withTransaction {
        if (customShares(total, shares.map { it.second }) == null) return@withTransaction false
        val id = java.util.UUID.randomUUID().toString()
        pending.insert(
            shares.mapIndexed { index, (name, amount) ->
                PendingShare(id, index, opened, total.paise, name, owners[name], amount.paise)
            }
        )
        matchPending()
        true
    }

    // Caller holds the same Room transaction as the payment import or voice confirmation.
    internal suspend fun matchPending() {
        val drafts = pending.all().drafts()
        if (drafts.isEmpty()) return
        val candidates = drafts.associateWith { draft ->
            paymentDao.similar(
                draft.total.paise,
                Direction.DEBIT,
                draft.createdAt - RECENT_MILLIS,
                draft.createdAt + RECENT_MILLIS
            ).mapNotNull { payment ->
                if (payment.inCash || payment.kind != PaymentKind.NORMAL || payment.possibleDuplicateOf != null ||
                    paymentDao.hasDuplicate(payment.id) || loans.countEntriesOf(payment.id) != 0
                ) {
                    return@mapNotNull null
                }
                val key = merchantKey(payment.counterparty)
                if (key != null && db.merchants().get(key)?.ownAccount == true) return@mapNotNull null
                PaymentItem(payment, payment.counterparty, payment.kind, null)
            }
        }
        val counts = candidates.values.flatten().groupingBy { it.id }.eachCount()
        for ((draft, items) in candidates) {
            val item = items.singleOrNull() ?: continue
            if (counts[item.id] == 1) applyPending(draft, item)
        }
    }

    suspend fun linkPending(id: String, item: PaymentItem): Boolean = db.withTransaction {
        val draft = pending.all().drafts().find { it.id == id } ?: return@withTransaction false
        applyPending(draft, item).also { if (it) matchPending() }
    }

    private suspend fun applyPending(draft: PendingVoice, item: PaymentItem): Boolean {
        if (item.payment.amount != draft.total || !splitFromVoice(item, draft.shares, draft.people)) return false
        pending.delete(draft.id)
        return true
    }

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

    val aliases = loans.observeAliases()

    val questions: Flow<List<RepaymentQuestion>> =
        combine(payments, people, aliases) { items, people, aliases ->
            if (people.none { it.balance.paise != 0L }) return@combine emptyList()
            val matcher = RepaymentMatcher(people, aliases.byIdentity())
            val disputed = items.mapNotNull { it.payment.possibleDuplicateOf }.toSet()
            items.mapNotNull { item ->
                if (item.id in disputed) null else matcher.match(item)
            }
        }.flowOn(Dispatchers.Default)

    fun questionFor(paymentId: Long): Flow<RepaymentQuestion?> =
        questions.map { all -> all.find { it.item.id == paymentId } }

    suspend fun addAlias(personId: Long, name: String, voiceOnly: Boolean = false): Boolean = db.withTransaction {
        val key = identityKey(name) ?: return@withTransaction false
        if (loans.person(personId) == null) return@withTransaction false
        if (loans.people().any { it.id != personId && identityKey(it.name) == key }) return@withTransaction false
        val old = loans.alias(key)
        if (old != null && old.personId != personId) return@withTransaction false
        if (name.length > 80 || (voiceOnly && name.any { !it.isLetter() && it !in " -'" })) {
            return@withTransaction false
        }
        if (old == null || old.voiceOnly || !voiceOnly) {
            loans.save(PersonAliasEntity(key, personId, name.trim(), old?.trustedSince, voiceOnly))
        }
        true
    }

    suspend fun removeAlias(alias: PersonAliasEntity) = loans.unlink(alias.personId, alias.merchantKey)

    suspend fun trust(alias: PersonAliasEntity, since: Long?) = db.withTransaction {
        val current = loans.alias(alias.merchantKey) ?: return@withTransaction
        if (current.personId == alias.personId && !current.voiceOnly) {
            loans.save(current.copy(label = current.label ?: current.merchantKey, trustedSince = since))
        }
    }

    /** Re-read the payment and balance under the write lock, including for stale notification actions. */
    suspend fun confirm(paymentId: Long, personId: Long, splitId: Long? = null, automatic: Boolean = false): Boolean =
        db.withTransaction {
            val payment = paymentDao.get(paymentId) ?: return@withTransaction false
            if (paymentDao.hasDuplicate(paymentId)) return@withTransaction false
            val merchant = merchantKey(payment.counterparty)?.let { db.merchants().get(it) }
            val merchants = if (merchant == null) emptyMap() else mapOf(merchant.merchantKey to merchant)
            val entries = loans.entries()
            val item = PaymentItem.from(payment, merchants, entries.filter { it.paymentId == paymentId })
            val byPerson = entries.groupBy { it.personId }
            val people = loans.people().map { balance(it, byPerson[it.id].orEmpty()) }
            val person = people.find { it.id == personId } ?: return@withTransaction false
            val aliases = loans.aliases().byIdentity()
            if (!item.canRepay(person)) return@withTransaction false
            val owner = aliases.linked(payment.counterparty)
            if (owner != null && owner.personId != personId) return@withTransaction false
            if (splitId != null) {
                if (payment.direction != Direction.CREDIT) return@withTransaction false
                val own = byPerson[personId].orEmpty()
                val due = openShares(own)[splitId] ?: return@withTransaction false
                val split = paymentDao.get(splitId) ?: return@withTransaction false
                if (split.kind != PaymentKind.NORMAL || payment.occurredAt <= split.occurredAt ||
                    payment.amountPaise > due.paise
                ) {
                    return@withTransaction false
                }
            } else if (RepaymentMatcher(people, aliases).match(item)?.person?.id != personId) {
                return@withTransaction false
            }
            if (automatic) {
                val trusted = owner?.trustedSince ?: return@withTransaction false
                if (payment.direction != Direction.CREDIT || payment.amount != person.balance ||
                    payment.occurredAt <= trusted || payment.origin != PaymentOrigin.AUTOMATIC ||
                    owner.merchantKey != identityKey(payment.counterparty) ||
                    payment.occurredAt <= (person.lastEntryAt ?: Long.MAX_VALUE)
                ) {
                    return@withTransaction false
                }
            }
            record(paymentId, PaymentKind.REPAYMENT, person.name, settlesPaymentId = splitId) != null
        }

    /** Only the live ingestion path calls this. Old payments always require confirmation. */
    suspend fun autoSettle(ids: List<Long>) {
        if (ids.isEmpty() || loans.aliases().none { it.trustedSince != null }) return
        val candidates = questions.first().filter { it.item.id in ids }
        candidates.groupBy { it.person.id }.values.forEach { matches ->
            matches.singleOrNull()?.let { confirm(it.item.id, it.person.id, automatic = true) }
        }
    }

    suspend fun settleCash(personId: Long, splitId: Long, amount: Money, at: Long): Boolean = db.withTransaction {
        val person = loans.person(personId) ?: return@withTransaction false
        val split = paymentDao.get(splitId) ?: return@withTransaction false
        val due = openShares(loans.entriesFor(personId))[splitId] ?: return@withTransaction false
        if (split.kind != PaymentKind.NORMAL || at < split.occurredAt || amount.paise !in 1..due.paise) {
            return@withTransaction false
        }
        recordCash(amount, Direction.CREDIT, PaymentKind.REPAYMENT, person.name, null, at, splitId) != null
    }

    /**
     * Marks a payment as lent, borrowed or repaid, replacing anything recorded for it before.
     * Returns the entry, or null when the payment no longer exists.
     */
    suspend fun record(
        paymentId: Long,
        kind: PaymentKind,
        personName: String,
        dueOn: Long? = null,
        settlesPaymentId: Long? = null
    ): Long? = db.withTransaction {
        val payment = paymentDao.get(paymentId) ?: return@withTransaction null
        requireMatching(kind, payment.direction)
        val person = findOrAdd(personName)
        loans.deleteEntriesOf(paymentId)
        paymentDao.update(payment.copy(kind = kind))
        if (!payment.inCash) learnName(payment.counterparty, person, kind)
        loans.insert(
            LedgerEntryEntity(
                personId = person.id,
                paymentId = paymentId,
                amountPaise = owedAfter(payment.direction, payment.amount).paise,
                occurredAt = payment.occurredAt,
                dueOn = dueOn.takeIf { kind != PaymentKind.REPAYMENT },
                settlesPaymentId = settlesPaymentId
            )
        )
    }

    suspend fun repayInCash(personId: Long, amount: Money, received: Boolean, at: Long): Boolean = db.withTransaction {
        val person = loans.person(personId) ?: return@withTransaction false
        val balance = balance(person, loans.entriesFor(personId)).balance.paise
        val due = if (received) balance else -balance
        if (amount.paise !in 1..due) return@withTransaction false
        val direction = if (received) Direction.CREDIT else Direction.DEBIT
        recordCash(amount, direction, PaymentKind.REPAYMENT, person.name, null, at) != null
    }

    /** A loan or repayment in cash, which no alert reports. */
    suspend fun recordCash(
        amount: Money,
        direction: Direction,
        kind: PaymentKind,
        personName: String,
        dueOn: Long?,
        at: Long,
        settlesPaymentId: Long? = null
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
        record(paymentId, kind, personName, dueOn, settlesPaymentId)
    }

    /** A voice preview must never overwrite a split or reclassify a payment changed while listening. */
    suspend fun splitFromVoice(
        preview: PaymentItem,
        shares: List<Pair<String, Money>>,
        expectedPeople: Map<String, Long>
    ): Boolean = db.withTransaction {
        val current = paymentDao.get(preview.id) ?: return@withTransaction false
        if (current != preview.payment || !preview.voiceEligible() || paymentDao.hasDuplicate(current.id) ||
            loans.countEntriesOf(current.id) != 0
        ) {
            return@withTransaction false
        }
        val merchant = merchantKey(current.counterparty)?.let { db.merchants().get(it) }
        if (merchant?.ownAccount == true) return@withTransaction false
        for ((name, _) in shares) {
            val owner = loans.personNamed(name)?.id ?: identityKey(name)?.let { loans.alias(it)?.personId }
            if (owner != expectedPeople[name]) return@withTransaction false
        }
        split(current.id, shares)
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
        val owner = identityKey(newName)?.let { loans.alias(it) }?.personId
        if (owner != null && owner != personId && owner != existing?.id) return@withTransaction personId
        when {
            newName.isEmpty() -> personId

            existing == null || existing.id == personId -> {
                loans.update(person.copy(name = newName))
                if (!person.name.equals(newName, ignoreCase = true)) addAlias(personId, person.name)
                personId
            }

            else -> {
                loans.moveEntriesOfPerson(personId, existing.id)
                loans.moveAliases(personId, existing.id)
                groups.mergePerson(personId, existing.id)
                loans.deletePerson(personId)
                addAlias(existing.id, person.name)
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
        loans.personNamed(trimmed)?.let { return it }
        val alias = identityKey(trimmed)?.let { loans.alias(it) }
        if (alias != null) loans.person(alias.personId)?.let { return it }
        return PersonEntity(name = trimmed).let { it.copy(id = loans.insert(it)) }
    }

    /**
     * Remembers whose name appeared in the alert. Lending can also mean paying a shop for someone, so a different name
     * is only trusted for a repayment.
     */
    private suspend fun learnName(counterparty: String?, person: PersonEntity, kind: PaymentKind) {
        val key = identityKey(counterparty) ?: return
        if (kind == PaymentKind.REPAYMENT || mayBeSamePerson(person.name, counterparty)) {
            if (loans.alias(key) == null) addAlias(person.id, counterparty ?: return)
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
