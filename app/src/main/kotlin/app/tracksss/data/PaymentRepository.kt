package app.tracksss.data

import androidx.room.withTransaction
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.categorise.cleanCategoryName
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.dedupe.DuplicateFinder
import app.tracksss.core.dedupe.ExistingPayment
import app.tracksss.core.dedupe.IncomingPayment
import app.tracksss.core.dedupe.Match
import app.tracksss.core.parse.AlertParser
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.ParseResult
import app.tracksss.core.parse.PaymentKind
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * @property sender for a notification, the app that showed it.
 * @property smsId the row in the phone's inbox, or null when the alert was delivered to the app as it arrived.
 * @property chatName the name of the conversation when a messaging app showed the text, otherwise null.
 */
data class IncomingAlert(
    val source: AlertSource,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val sentAt: Long?,
    val smsId: Long?,
    val chatName: String? = null
)

/** Turns alerts into payments and applies the user's corrections. Each change is one database transaction. */
class PaymentRepository(private val db: TracksssDatabase) {
    private val paymentDao = db.payments()
    private val alerts = db.alerts()
    private val merchants = db.merchants()
    private val loans = db.loans()
    private val ownCategories = db.ownCategories()

    /** Every payment, newest first. */
    val payments: Flow<List<PaymentItem>> =
        combine(paymentDao.observeAll(), merchants.observeAll(), loans.observeEntries()) {
                payments,
                merchants,
                entries
            ->
            val byKey = merchants.associateBy { it.merchantKey }
            val byPayment = entries.groupBy { it.paymentId }
            payments.map { PaymentItem.from(it, byKey, byPayment[it.id].orEmpty()) }
        }.flowOn(Dispatchers.Default)
    val unclearAlerts: Flow<List<AlertEntity>> = alerts.observeForReview()

    /** The categories the user added, by name. */
    val categories: Flow<List<OwnCategory>> = ownCategories.observeAll().map { all -> all.map { OwnCategory(it.name) } }

    fun alertsFor(paymentId: Long): Flow<List<AlertEntity>> = alerts.observeForPayment(paymentId)

    /** Safe to call again with alerts that were already processed. Returns the payments that were added. */
    suspend fun process(incoming: List<IncomingAlert>, origin: PaymentOrigin): List<Long> = db.withTransaction {
        val added = incoming.mapNotNull { process(it, origin) }
        if (added.isNotEmpty()) LoanRepository(db, payments).matchPending()
        added
    }

    /** Returns the new payment, or null when the alert didn't add one. */
    private suspend fun process(alert: IncomingAlert, origin: PaymentOrigin): Long? {
        val result = AlertParser.parse(alert.chatName ?: alert.sender, alert.body, isChat = alert.chatName != null)
        if (result is ParseResult.Ignored || alreadySeen(alert)) return null
        val row =
            AlertEntity(
                source = alert.source,
                sender = alert.sender,
                body = alert.body,
                receivedAt = alert.receivedAt,
                sentAt = alert.sentAt,
                smsId = alert.smsId,
                seenLive = alert.smsId == null,
                status = AlertStatus.REVIEW,
                reviewReason = (result as? ParseResult.NeedsReview)?.reason,
                paymentId = null
            )
        if (result !is ParseResult.Payment) {
            alerts.insert(row)
            return null
        }

        val match = findMatch(result, alert.receivedAt, sourceName(alert.source, alert.sender))
        val paymentId =
            when (match) {
                is Match.Same -> match.id
                is Match.Unsure -> paymentDao.insert(result.toEntity(alert.receivedAt, origin, match.id))
                Match.None -> paymentDao.insert(result.toEntity(alert.receivedAt, origin))
            }
        alerts.insert(row.copy(status = AlertStatus.PAYMENT, paymentId = paymentId))
        if (match is Match.Same) refreshDetails(paymentId)
        return paymentId.takeUnless { match is Match.Same }
    }

    /**
     * The same SMS can reach the app twice: as it arrives, and later from the inbox. The two copies are paired one
     * to one, so a second real payment with identical text is still counted.
     */
    private suspend fun alreadySeen(alert: IncomingAlert): Boolean {
        if (alert.source == AlertSource.NOTIFICATION) return isRepost(alert)
        if (alert.smsId != null) {
            val known = alerts.bySmsId(alert.smsId)
            if (known != null) {
                if (known.sender == alert.sender && known.body == alert.body) return true
                // The phone reused the number for another message, for example after the inbox was cleared.
                alerts.update(known.copy(smsId = null, seenLive = true))
            }
        }
        val twin =
            alerts
                .sameText(AlertSource.SMS, alert.sender, alert.body)
                .filter { if (alert.smsId != null) it.smsId == null else !it.seenLive }
                .filter { timeApart(it, alert) <= SAME_SMS_WINDOW_MILLIS }
                .minByOrNull { timeApart(it, alert) }
                ?: return false
        alerts.update(if (alert.smsId != null) twin.copy(smsId = alert.smsId) else twin.copy(seenLive = true))
        return true
    }

    /**
     * Apps show the same notification again after small changes, and Android hands over the ones still showing whenever
     * the listener restarts. Nobody can finish two equal payments within seconds, so anything that close is a repeat.
     */
    private suspend fun isRepost(alert: IncomingAlert) = alerts.sameText(alert.source, alert.sender, alert.body).any {
        (alert.sentAt != null && it.sentAt == alert.sentAt) ||
            abs(it.receivedAt - alert.receivedAt) <= REPOST_WINDOW_MILLIS
    }

    /** Some phones record when an SMS arrived and others when it was sent, so any of the times may agree. */
    private fun timeApart(a: AlertEntity, b: IncomingAlert): Long =
        listOfNotNull(a.receivedAt, a.sentAt).minOf { first ->
            listOfNotNull(b.receivedAt, b.sentAt).minOf { second -> abs(first - second) }
        }

    /** All SMS count as one source, and each app as its own. */
    private fun sourceName(source: AlertSource, sender: String) = if (source == AlertSource.SMS) "sms" else sender

    private suspend fun findMatch(payment: ParseResult.Payment, at: Long, source: String): Match {
        val window = DuplicateFinder.REFERENCE_WINDOW_MILLIS
        val existing =
            paymentDao
                .similar(
                    payment.amount.paise,
                    payment.direction,
                    from = at - window,
                    to = at + window
                ).map { row ->
                    val sources = alerts.forPayment(row.id).map { sourceName(it.source, it.sender) }.toSet()
                    ExistingPayment(
                        row.id,
                        row.amount,
                        row.direction,
                        row.occurredAt,
                        row.reference,
                        sources,
                        row.counterparty
                    )
                }
        return DuplicateFinder.find(
            IncomingPayment(payment.amount, payment.direction, at, payment.reference, source, payment.counterparty),
            existing
        )
    }

    /**
     * Fills a payment's details from all of its alerts. SMS come first whatever order they arrived in, so a shop keeps
     * the same name, and its category, with and without a notification. A real name still beats a payment address.
     */
    private suspend fun refreshDetails(paymentId: Long) {
        val payment = paymentDao.get(paymentId) ?: return
        val details =
            alerts.forPayment(paymentId).sortedBy {
                it.source
            }.map { AlertParser.resolve(it.body, payment.amount, payment.direction) }
        if (details.isEmpty()) return
        val names = details.mapNotNull { it.counterparty }
        paymentDao.update(
            payment.copy(
                accountEnding = details.firstNotNullOfOrNull { it.accountEnding },
                counterparty = names.firstOrNull { '@' !in it } ?: names.firstOrNull() ?: payment.counterparty,
                reference = details.firstNotNullOfOrNull { it.reference }
            )
        )
    }

    /** Undoes a merge: this alert becomes a payment of its own. */
    suspend fun separate(alertId: Long) = db.withTransaction {
        val alert = alerts.get(alertId) ?: return@withTransaction
        val old = alert.paymentId?.let { paymentDao.get(it) } ?: return@withTransaction
        if (alerts.forPayment(old.id).size < 2) return@withTransaction
        val details = AlertParser.resolve(alert.body, old.amount, old.direction)
        val newId = paymentDao.insert(details.toEntity(alert.receivedAt, old.origin))
        alerts.update(alert.copy(paymentId = newId))
        refreshDetails(old.id)
    }

    suspend fun confirmSame(paymentId: Long) = db.withTransaction {
        val payment = paymentDao.get(paymentId) ?: return@withTransaction
        val otherId = payment.possibleDuplicateOf ?: return@withTransaction
        alerts.forPayment(paymentId).forEach { alerts.update(it.copy(paymentId = otherId)) }
        paymentDao.repointDuplicates(paymentId, otherId)
        val other = paymentDao.get(otherId) ?: return@withTransaction
        val moveLoan = loans.countEntriesOf(paymentId) > 0 && loans.countEntriesOf(otherId) == 0
        if (moveLoan) {
            loans.moveEntriesOfPayment(paymentId, otherId)
            loans.moveSettlements(paymentId, otherId)
        }
        paymentDao.update(
            other.copy(
                category = other.category ?: payment.category,
                kind = if (moveLoan) payment.kind else other.kind
            )
        )
        paymentDao.delete(paymentId)
        refreshDetails(otherId)
    }

    suspend fun confirmDifferent(paymentId: Long) = db.withTransaction {
        paymentDao.get(paymentId)?.let { paymentDao.update(it.copy(possibleDuplicateOf = null)) }
    }

    /** Turns an unclear alert into a payment, using the amount and direction the user gave. */
    suspend fun resolve(alertId: Long, amount: Money, direction: Direction) = db.withTransaction {
        val alert = alerts.get(alertId)?.takeIf { it.status == AlertStatus.REVIEW } ?: return@withTransaction
        val details = AlertParser.resolve(alert.body, amount, direction)
        // The same payment may already be here from another source that was clearer.
        val match = findMatch(details, alert.receivedAt, sourceName(alert.source, alert.sender))
        val paymentId = when (match) {
            is Match.Same -> match.id

            is Match.Unsure ->
                paymentDao.insert(details.toEntity(alert.receivedAt, PaymentOrigin.AUTOMATIC, match.id))

            Match.None -> paymentDao.insert(details.toEntity(alert.receivedAt, PaymentOrigin.AUTOMATIC))
        }
        alerts.update(alert.copy(status = AlertStatus.PAYMENT, paymentId = paymentId))
        if (match is Match.Same) refreshDetails(paymentId)
    }

    /** The alert is kept, marked as dismissed, so the next inbox scan doesn't bring it back. */
    suspend fun dismiss(alertId: Long) = db.withTransaction {
        alerts.get(alertId)?.let { alerts.update(it.copy(status = AlertStatus.DISMISSED, paymentId = null)) }
    }

    /**
     * A category of the user's own is added to their list if it isn't there yet.
     *
     * @param forEveryPayment also use the category for all other payments with the same name, past and future.
     */
    suspend fun setCategory(paymentId: Long, category: Category, forEveryPayment: Boolean) = db.withTransaction {
        val payment = paymentDao.get(paymentId) ?: return@withTransaction
        val saved = if (category is OwnCategory) findOrAdd(category.name) ?: return@withTransaction else category
        val changed = forEveryPayment && updateMerchant(payment) { it.copy(category = saved) }
        paymentDao.update(payment.copy(category = saved.takeUnless { changed }))
    }

    /** "friend" finds "Friend", so the list doesn't fill up with spellings of one category. */
    private suspend fun findOrAdd(typed: String): OwnCategory? {
        val name = cleanCategoryName(typed) ?: return null
        ownCategories.insert(OwnCategoryEntity(name))
        return ownCategories.named(name)?.let { OwnCategory(it.name) }
    }

    /** Applies to everything in the category. Using the name of another one joins the two. */
    suspend fun renameCategory(category: OwnCategory, name: String) = db.withTransaction {
        val newName = cleanCategoryName(name) ?: return@withTransaction
        ownCategories.delete(category.name)
        val renamed = findOrAdd(newName) ?: return@withTransaction
        paymentDao.replaceCategory(category, renamed)
        merchants.replaceCategory(category, renamed)
    }

    /** Payments stay. They get the category the app would have chosen, or none. */
    suspend fun deleteCategory(category: OwnCategory) = db.withTransaction {
        ownCategories.delete(category.name)
        paymentDao.replaceCategory(category, null)
        merchants.replaceCategory(category, null)
    }

    /**
     * Marking a named payment as a transfer between the user's own accounts covers every payment with that name, so it
     * only has to be done once. The other kinds describe a single payment.
     */
    suspend fun setKind(paymentId: Long, kind: PaymentKind) = db.withTransaction {
        require(!kind.isLoan) { "Loans need a person. Use LoanRepository.record." }
        loans.deleteEntriesOf(paymentId)
        val payment = paymentDao.get(paymentId) ?: return@withTransaction
        val isOwnAccount = kind == PaymentKind.SELF_TRANSFER
        val changed = updateMerchant(payment) { it.copy(ownAccount = isOwnAccount) }
        paymentDao.update(payment.copy(kind = if (isOwnAccount && changed) PaymentKind.NORMAL else kind))
    }

    /** Applies to every payment with the same name. A payment without a name gets this one. */
    suspend fun rename(paymentId: Long, name: String) = db.withTransaction {
        val payment = paymentDao.get(paymentId) ?: return@withTransaction
        val newName = name.trim().ifEmpty { null }
        if (!updateMerchant(payment) { it.copy(name = newName) }) {
            paymentDao.update(payment.copy(counterparty = newName))
        }
    }

    /** Returns false when the payment has no name to remember the change by. */
    private suspend fun updateMerchant(payment: PaymentEntity, change: (MerchantEntity) -> MerchantEntity): Boolean {
        val key = merchantKey(payment.counterparty) ?: return false
        merchants.save(change(merchants.get(key) ?: MerchantEntity(key)))
        return true
    }

    suspend fun addCash(amount: Money, name: String, category: Category?, at: Long) {
        paymentDao.insert(
            PaymentEntity(
                amountPaise = amount.paise,
                direction = Direction.DEBIT,
                kind = PaymentKind.NORMAL,
                occurredAt = at,
                accountEnding = null,
                counterparty = name.trim().ifEmpty { null },
                reference = null,
                origin = PaymentOrigin.MANUAL,
                category = category,
                inCash = true
            )
        )
    }

    suspend fun remove(paymentId: Long) = db.withTransaction {
        alerts.forPayment(paymentId).forEach {
            alerts.update(it.copy(status = AlertStatus.DISMISSED, paymentId = null))
        }
        paymentDao.repointDuplicates(paymentId, null)
        paymentDao.delete(paymentId)
    }

    private fun ParseResult.Payment.toEntity(
        occurredAt: Long,
        origin: PaymentOrigin,
        possibleDuplicateOf: Long? = null
    ) = PaymentEntity(
        amountPaise = amount.paise,
        direction = direction,
        kind = kind,
        occurredAt = occurredAt,
        accountEnding = accountEnding,
        counterparty = counterparty,
        reference = reference,
        origin = origin,
        possibleDuplicateOf = possibleDuplicateOf
    )

    private companion object {
        const val REPOST_WINDOW_MILLIS = 30 * 1000L
        const val SAME_SMS_WINDOW_MILLIS = 10 * 60 * 1000L
    }
}
