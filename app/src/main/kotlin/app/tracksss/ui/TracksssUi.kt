package app.tracksss.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.core.voice.VoiceCommand
import app.tracksss.data.LoanRepository
import app.tracksss.data.PaymentFilter
import app.tracksss.data.PaymentRepository
import app.tracksss.data.RepaymentQuestion
import app.tracksss.data.byIdentity
import app.tracksss.data.canRepay
import app.tracksss.data.linked
import app.tracksss.data.openShares
import app.tracksss.ingest.ScanProgress
import app.tracksss.ui.apps.AppsScreen
import app.tracksss.ui.cash.AddCashScreen
import app.tracksss.ui.detail.OwnCategories
import app.tracksss.ui.detail.PaymentDetailScreen
import app.tracksss.ui.detail.PersonShare
import app.tracksss.ui.home.HomeScreen
import app.tracksss.ui.loans.FriendGroupsScreen
import app.tracksss.ui.loans.Identities
import app.tracksss.ui.loans.LoanDetails
import app.tracksss.ui.loans.LoanScreen
import app.tracksss.ui.loans.MonthlySettlementsScreen
import app.tracksss.ui.loans.PeopleScreen
import app.tracksss.ui.loans.PersonScreen
import app.tracksss.ui.payments.PaymentsScreen
import app.tracksss.ui.review.PossibleRepayment
import app.tracksss.ui.review.ReviewScreen
import app.tracksss.ui.settings.SettingsControls
import app.tracksss.ui.settings.SettingsScreen
import app.tracksss.ui.split.BillScreen
import app.tracksss.ui.split.SplitScreen
import app.tracksss.ui.trends.TrendsScreen
import app.tracksss.ui.voice.PendingPanel
import app.tracksss.ui.voice.VoiceSplitScreen
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SmsAccess { NOT_ASKED, BLOCKED, ALLOWED }

/** A screen that a notification asked to open. */
sealed interface OpenRequest {
    data class Payment(val id: Long) : OpenRequest

    data class Loan(val paymentId: Long) : OpenRequest

    data class Voice(val paymentId: Long?) : OpenRequest

    data class Split(val paymentId: Long) : OpenRequest

    data class Person(val id: Long) : OpenRequest
}

private enum class Screen {
    HOME,
    PAYMENTS,
    DETAIL,
    REVIEW,
    ADD_CASH,
    LOAN,
    PEOPLE,
    PERSON,
    GROUPS,
    SETTLEMENTS,
    VOICE,
    SPLIT,
    BILL,
    APPS,
    SETTINGS,
    TRENDS
}

private val Tab.screen: Screen
    get() = when (this) {
        Tab.HOME -> Screen.HOME
        Tab.PAYMENTS -> Screen.PAYMENTS
        Tab.PEOPLE -> Screen.PEOPLE
        Tab.TRENDS -> Screen.TRENDS
    }

/** @param scope runs changes to payments, so leaving a screen never cancels one halfway. */
@Composable
fun TracksssUi(
    repository: PaymentRepository,
    loans: LoanRepository,
    requested: MutableStateFlow<OpenRequest?>,
    onDueDate: (entryId: Long, dueOn: Long) -> Unit,
    onPaymentSeen: (Long) -> Unit,
    scope: CoroutineScope,
    scanProgress: StateFlow<ScanProgress?>,
    smsAccess: StateFlow<SmsAccess>,
    onAllowSms: () -> Unit,
    onOpenSettings: () -> Unit,
    appChoice: Flow<Set<String>?>,
    notificationAccess: StateFlow<Boolean>,
    onAllowApp: (packageName: String, allow: Boolean) -> Unit,
    onDeclineApps: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    settings: SettingsControls
) {
    // The screens that lead to the current one, so Back returns the way the user came.
    var screens by rememberSaveable { mutableStateOf(listOf(Screen.HOME)) }
    var paymentId by rememberSaveable { mutableLongStateOf(0) }
    var filter by rememberSaveable { mutableStateOf(PaymentFilter()) }
    var month by rememberSaveable { mutableStateOf(YearMonth.now()) }
    // For the loan screen: the payment it is about, or 0 for a new cash loan.
    var loanPaymentId by rememberSaveable { mutableLongStateOf(0) }
    var loanKind by rememberSaveable { mutableStateOf(PaymentKind.LENT) }
    var voiceSession by remember { mutableLongStateOf(0) }
    var voiceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var splitPaymentId by rememberSaveable { mutableLongStateOf(0) }
    var personId by rememberSaveable { mutableLongStateOf(0) }
    val savedScreens = rememberSaveableStateHolder()
    val payments by repository.payments.collectAsState(initial = null)
    val ownCategories by repository.categories.collectAsState(initial = emptyList())
    val unclearAlerts by repository.unclearAlerts.collectAsState(initial = emptyList())
    val people by loans.people.collectAsState(initial = emptyList())
    val loanEntries by loans.entries.collectAsState(initial = emptyList())
    val pending by loans.pendingSplits.collectAsState(initial = emptyList())
    val groups by loans.friendGroups.collectAsState(initial = emptyList())
    val aliases by loans.aliases.collectAsState(initial = emptyList())
    val context = LocalContext.current.applicationContext
    val questions by loans.questions.collectAsState(initial = emptyList())
    val request by requested.collectAsState()
    val access by smsAccess.collectAsState()
    val progress by scanProgress.collectAsState()
    val allowedApps by appChoice.collectAsState(initial = emptySet())
    val backupReminder by settings.backupReminder.collectAsState(initial = null)
    val canReadApps by notificationAccess.collectAsState()

    fun open(screen: Screen) {
        screens = screens + screen
    }

    fun back() {
        savedScreens.removeState(screens.last())
        screens = screens.dropLast(1)
    }

    /** Back from any tab leads to Home. */
    fun openTab(tab: Tab, newFilter: PaymentFilter = PaymentFilter()) {
        filter = newFilter
        val target = listOf(Screen.HOME, tab.screen).distinct()
        (screens - target.toSet()).forEach(savedScreens::removeState)
        screens = target
    }

    fun submit(action: suspend () -> Boolean) {
        scope.launch {
            if (!action()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.check_changed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun confirm(question: RepaymentQuestion) {
        val id = question.item.id
        submit { loans.confirm(id, question.person.id).also { if (it) onPaymentSeen(id) } }
    }

    fun decline(id: Long) {
        onPaymentSeen(id)
        scope.launch { loans.notARepayment(id) }
    }

    fun openPayment(id: Long) {
        paymentId = id
        onPaymentSeen(id)
        open(Screen.DETAIL)
    }

    fun openLoan(paymentId: Long, kind: PaymentKind) {
        loanPaymentId = paymentId
        loanKind = kind
        onPaymentSeen(paymentId)
        open(Screen.LOAN)
    }

    fun openSplit(paymentId: Long) {
        splitPaymentId = paymentId
        onPaymentSeen(paymentId)
        open(Screen.SPLIT)
    }

    /** Who owes what for a payment. Two entries for one person, after joining two names, are shown as one. */
    fun sharesOf(paymentId: Long): List<PersonShare> = loanEntries
        .filter { it.item.id == paymentId }
        .groupBy { it.entry.personId }
        .mapNotNull { (id, entries) ->
            val person = people.find { it.id == id } ?: return@mapNotNull null
            val history = loanEntries.filter { it.entry.personId == id }.map { it.entry }
            val remaining = openShares(history)[paymentId] ?: Money(0)
            val amount = entries.fold(Money(0)) { sum, it -> sum + Money(it.entry.amountPaise) }
            PersonShare(id, person.name, amount, remaining)
        }

    fun openPerson(id: Long) {
        personId = id
        open(Screen.PERSON)
    }

    fun change(action: suspend PaymentRepository.() -> Unit) {
        scope.launch { repository.action() }
    }

    fun saveLoan(loan: LoanDetails) {
        val id = loanPaymentId
        scope.launch {
            val entryId = if (id != 0L) {
                loans.record(id, loan.kind, loan.person, loan.dueOn)
            } else {
                val amount = loan.amount ?: return@launch
                loans.recordCash(amount, loan.direction, loan.kind, loan.person, loan.dueOn, System.currentTimeMillis())
            }
            if (entryId != null && loan.dueOn != null) onDueDate(entryId, loan.dueOn)
        }
    }

    // Waits for the payments, because the loan screen needs to know which way the money went.
    LaunchedEffect(request, payments == null) {
        val target = request ?: return@LaunchedEffect
        val loaded = payments ?: return@LaunchedEffect
        requested.value = null
        screens.forEach(savedScreens::removeState)
        screens = listOf(Screen.HOME)
        when (target) {
            is OpenRequest.Payment -> openPayment(target.id)

            is OpenRequest.Person -> openPerson(target.id)

            is OpenRequest.Voice -> {
                voiceSession++
                voiceId = target.paymentId
                open(Screen.VOICE)
            }

            is OpenRequest.Split -> openSplit(target.paymentId)

            is OpenRequest.Loan -> loaded.find { it.id == target.paymentId }?.let {
                val isDebit = it.payment.direction == Direction.DEBIT
                openLoan(it.id, if (isDebit) PaymentKind.LENT else PaymentKind.BORROWED)
            }
        }
    }

    BackHandler(enabled = screens.size > 1, onBack = ::back)
    TracksssTheme {
        val screen = screens.last()
        val tabs = @Composable {
            Tab.entries.find { it.screen == screen }?.let { Tabs(it, onOpen = { tab -> openTab(tab) }) }
            Unit
        }
        savedScreens.SaveableStateProvider(screen) {
            when (screen) {
                Screen.HOME -> HomeScreen(
                    payments = payments,
                    month = month,
                    reviewCount = unclearAlerts.size +
                        payments.orEmpty().count { it.payment.possibleDuplicateOf != null } + questions.size,
                    people = people,
                    smsAccess = access,
                    progress = progress,
                    onMonth = { month = it },
                    onAllowSms = onAllowSms,
                    onOpenSettings = onOpenSettings,
                    onOpenReview = { open(Screen.REVIEW) },
                    onOpenPayment = ::openPayment,
                    onOpenCategory = {
                        openTab(
                            Tab.PAYMENTS,
                            PaymentFilter(month = month, category = it, onlyUncategorised = it == null)
                        )
                    },
                    onSeeAll = { openTab(Tab.PAYMENTS) },
                    onOpenPeople = { openTab(Tab.PEOPLE) },
                    onAddCash = { open(Screen.ADD_CASH) },
                    pendingSplits = {
                        for (draft in pending) {
                            key(draft.id) {
                                PendingPanel(
                                    draft,
                                    payments.orEmpty(),
                                    link = { item -> submit { loans.linkPending(draft.id, item) } },
                                    discard = { scope.launch { loans.discardPending(draft.id) } }
                                )
                            }
                        }
                    },
                    onVoice = {
                        voiceId = null
                        open(Screen.VOICE)
                    },
                    allowedApps = allowedApps,
                    canReadApps = canReadApps,
                    onOpenApps = { open(Screen.APPS) },
                    onDeclineApps = onDeclineApps,
                    backupDue = backupReminder?.let { it < System.currentTimeMillis() } == true,
                    onSnoozeBackup = settings.onSnoozeBackup,
                    onOpenSettingsScreen = { open(Screen.SETTINGS) },
                    tabs = tabs
                )

                Screen.TRENDS -> payments?.let { TrendsScreen(it, firstMonth = month, tabs = tabs) }

                Screen.SETTINGS -> SettingsScreen(
                    controls = settings,
                    paymentCount = payments.orEmpty().size,
                    onBack = ::back,
                    onOpenApps = { open(Screen.APPS) }
                )

                Screen.APPS -> AppsScreen(
                    allowed = allowedApps.orEmpty(),
                    hasAccess = canReadApps,
                    onBack = ::back,
                    onAllow = onAllowApp,
                    onOpenAccess = onOpenNotificationAccess,
                    onOpenAppInfo = onOpenSettings
                )

                Screen.PAYMENTS -> PaymentsScreen(
                    payments = payments.orEmpty(),
                    ownCategories = ownCategories,
                    filter = filter,
                    onFilter = { filter = it },
                    onOpenPayment = ::openPayment,
                    tabs = tabs
                )

                Screen.DETAIL -> {
                    val alerts by remember(paymentId) { repository.alertsFor(paymentId) }
                        .collectAsState(initial = emptyList())
                    val splitId = paymentId
                    val byKey = remember(aliases) { aliases.byIdentity() }
                    val disputed =
                        remember(payments) { payments.orEmpty().mapNotNull { it.payment.possibleDuplicateOf }.toSet() }
                    val source = payments?.find { it.id == splitId }
                    PaymentDetailScreen(
                        repayment = {
                            questions.find { it.item.id == splitId }?.let { q ->
                                PossibleRepayment(q, { confirm(q) }, { decline(q.item.id) })
                            }
                        },
                        candidates = { share ->
                            val person = people.find { it.id == share.id }
                            if (person == null || source == null || share.remaining.paise == 0L) {
                                emptyList()
                            } else {
                                payments.orEmpty().filter { candidate ->
                                    val p = candidate.payment
                                    val owner = byKey.linked(p.counterparty)
                                    p.direction == Direction.CREDIT && p.occurredAt > source.payment.occurredAt &&
                                        p.amountPaise <= share.remaining.paise && candidate.canRepay(person) &&
                                        candidate.id !in disputed && (owner == null || owner.personId == share.id)
                                }.sortedByDescending { candidate ->
                                    questions.any { it.person.id == share.id && it.item.id == candidate.id }
                                }
                            }
                        },
                        onSettle = { share, amount, bankId ->
                            submit {
                                if (bankId == null) {
                                    loans.settleCash(share.id, splitId, amount, System.currentTimeMillis())
                                } else {
                                    loans.confirm(bankId, share.id, splitId).also { if (it) onPaymentSeen(bankId) }
                                }
                            }
                        },
                        item = payments?.find { it.id == paymentId },
                        alerts = alerts,
                        onBack = ::back,
                        onRename = { change { rename(paymentId, it) } },
                        onCategory = { category, all -> change { setCategory(paymentId, category, all) } },
                        ownCategories = OwnCategories(
                            all = ownCategories,
                            onRename = { category, name -> change { renameCategory(category, name) } },
                            onDelete = { change { deleteCategory(it) } }
                        ),
                        onKind = { change { setKind(paymentId, it) } },
                        onLoan = { openLoan(paymentId, it) },
                        people = sharesOf(paymentId),
                        onOpenPerson = ::openPerson,
                        onSplit = { openSplit(paymentId) },
                        onSeparate = { change { separate(it) } },
                        onRemove = {
                            change { remove(paymentId) }
                            back()
                        }
                    )
                }

                Screen.REVIEW -> ReviewScreen(
                    alerts = unclearAlerts,
                    payments = payments.orEmpty(),
                    questions = questions,
                    onBack = ::back,
                    onResolve = { id, amount, direction -> change { resolve(id, amount, direction) } },
                    onDismiss = { change { dismiss(it) } },
                    onSame = { change { confirmSame(it) } },
                    onDifferent = { change { confirmDifferent(it) } },
                    onRepaid = ::confirm,
                    onNotRepaid = ::decline
                )

                Screen.LOAN -> {
                    val item = payments?.find { it.id == loanPaymentId }
                    val entry = loanEntries.find { it.item.id == loanPaymentId }
                    if (loanPaymentId == 0L || item != null) {
                        LoanScreen(
                            item = item,
                            firstKind = loanKind,
                            firstPerson = people.find { it.id == entry?.entry?.personId }?.name
                                ?: questions.find { it.item.id == loanPaymentId }?.person?.name,
                            firstDueOn = entry?.entry?.dueOn,
                            people = people,
                            onBack = ::back,
                            onSave = {
                                saveLoan(it)
                                back()
                            }
                        )
                    }
                }

                Screen.PEOPLE -> PeopleScreen(
                    people = people,
                    tabs = tabs,
                    onOpen = ::openPerson,
                    onAddCashLoan = { openLoan(0, PaymentKind.LENT) },
                    onAddFriendBill = { open(Screen.BILL) },
                    onGroups = { open(Screen.GROUPS) },
                    onSettlements = { open(Screen.SETTLEMENTS) }
                )

                Screen.SETTLEMENTS -> MonthlySettlementsScreen(people, loanEntries, onBack = ::back)

                Screen.GROUPS -> FriendGroupsScreen(
                    groups = groups,
                    people = people,
                    onSave = loans::saveGroup,
                    onDelete = loans::deleteGroup,
                    onBack = ::back
                )

                Screen.VOICE -> key(voiceSession) {
                    val categoryNames = (BuiltInCategory.entries + ownCategories).associateBy { categoryLabel(it) }
                    VoiceSplitScreen(
                        target = voiceId,
                        payments = payments.orEmpty(),
                        people = people,
                        aliases = aliases,
                        groups = groups,
                        categories = categoryNames,
                        repayments = questions,
                        saveAssistant = { draft ->
                            val now = System.currentTimeMillis()
                            when (val command = draft.command) {
                                is VoiceCommand.CashExpense -> {
                                    repository.addCash(command.amount, command.description, category = null, at = now)
                                    true
                                }

                                is VoiceCommand.Repayment -> {
                                    val owner = checkNotNull(draft.personId)
                                    val bank = draft.bankId
                                    if (bank != null) {
                                        loans.confirm(bank, owner)
                                    } else {
                                        loans.repayInCash(owner, command.amount, command.received, now)
                                    }
                                }

                                else -> false
                            }
                        },
                        onBack = ::back,
                        onSettings = onOpenSettings,
                        onManual = { id ->
                            back()
                            openSplit(id)
                        },
                        onSave = { item, allocation, owners ->
                            loans.splitFromVoice(item, allocation.others, owners)
                        },
                        onQueue = { total, allocation, owners, opened ->
                            loans.queueVoice(total, allocation.others, owners, opened)
                        },
                        rememberName = { name, person -> loans.addAlias(person.id, name, voiceOnly = true) },
                        onSaved = { id ->
                            back()
                            if (id != null) {
                                openPayment(id)
                            } else {
                                Toast.makeText(context, R.string.voice_queued, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                Screen.SPLIT -> payments?.find { it.id == splitPaymentId }?.let { item ->
                    val current = sharesOf(item.id).map { it.name to it.amount }.takeIf { item.isSplit }.orEmpty()
                    // The entries can arrive just after the payments, and the form is filled in only once.
                    if (!item.isSplit || current.isNotEmpty()) {
                        SplitScreen(
                            item = item,
                            current = current,
                            people = people,
                            onBack = ::back,
                            onSave = { shares ->
                                scope.launch { loans.split(item.id, shares) }
                                back()
                            }
                        )
                    }
                }

                Screen.BILL -> BillScreen(
                    people = people,
                    ownCategories = ownCategories,
                    onBack = ::back,
                    onSave = {
                        scope.launch { loans.recordFriendPaid(it.share, it.person, it.name, it.category, it.at) }
                        back()
                    }
                )

                Screen.PERSON -> {
                    val id = personId
                    val person = people.find { it.id == id }
                    val senders = remember(payments, aliases) {
                        val linked = aliases.byIdentity()
                        payments.orEmpty().asSequence()
                            .filter { it.payment.direction == Direction.CREDIT && it.kind == PaymentKind.NORMAL }
                            .mapNotNull { it.payment.counterparty }
                            .filter { linked.linked(it) == null }
                            .distinct().take(8).toList()
                    }
                    PersonScreen(
                        person = person,
                        entries = loanEntries.filter { it.entry.personId == id },
                        aliases = aliases,
                        people = people,
                        onBack = ::back,
                        onOpenPayment = ::openPayment,
                        onRename = { name -> scope.launch { personId = loans.renamePerson(id, name) } }
                    ) { merge ->
                        if (person != null) {
                            Identities(
                                person,
                                people,
                                aliases,
                                senders,
                                onAdd = { name -> submit { loans.addAlias(id, name) } },
                                onRemove = { scope.launch { loans.removeAlias(it) } },
                                onTrust = { alias, enabled ->
                                    scope.launch {
                                        loans.trust(alias, if (enabled) System.currentTimeMillis() else null)
                                    }
                                },
                                onMerge = merge
                            )
                            questions.filter { it.person.id == id }.forEach { question ->
                                PossibleRepayment(question, { confirm(question) }, { decline(question.item.id) })
                            }
                        }
                    }
                }

                Screen.ADD_CASH -> AddCashScreen(
                    ownCategories = ownCategories,
                    onBack = ::back,
                    onSave = { amount, name, category, at ->
                        change { addCash(amount, name, category, at) }
                        back()
                    }
                )
            }
        }
    }
}
