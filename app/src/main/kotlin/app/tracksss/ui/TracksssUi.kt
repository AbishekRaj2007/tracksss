package app.tracksss.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.LoanRepository
import app.tracksss.data.PaymentFilter
import app.tracksss.data.PaymentRepository
import app.tracksss.ingest.ScanProgress
import app.tracksss.ui.apps.AppsScreen
import app.tracksss.ui.cash.AddCashScreen
import app.tracksss.ui.detail.OwnCategories
import app.tracksss.ui.detail.PaymentDetailScreen
import app.tracksss.ui.detail.PersonShare
import app.tracksss.ui.home.HomeScreen
import app.tracksss.ui.loans.LoanDetails
import app.tracksss.ui.loans.LoanScreen
import app.tracksss.ui.loans.PeopleScreen
import app.tracksss.ui.loans.PersonScreen
import app.tracksss.ui.payments.PaymentsScreen
import app.tracksss.ui.review.ReviewScreen
import app.tracksss.ui.settings.SettingsControls
import app.tracksss.ui.settings.SettingsScreen
import app.tracksss.ui.split.BillScreen
import app.tracksss.ui.split.SplitScreen
import app.tracksss.ui.trends.TrendsScreen
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class SmsAccess { NOT_ASKED, BLOCKED, ALLOWED }

/** A screen that a notification asked to open. */
sealed interface OpenRequest {
    data class Payment(val id: Long) : OpenRequest

    data class Loan(val paymentId: Long) : OpenRequest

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
    SPLIT,
    BILL,
    APPS,
    SETTINGS,
    TRENDS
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
    var splitPaymentId by rememberSaveable { mutableLongStateOf(0) }
    var personId by rememberSaveable { mutableLongStateOf(0) }
    val savedScreens = rememberSaveableStateHolder()
    val payments by repository.payments.collectAsState(initial = null)
    val ownCategories by repository.categories.collectAsState(initial = emptyList())
    val unclearAlerts by repository.unclearAlerts.collectAsState(initial = emptyList())
    val people by loans.people.collectAsState(initial = emptyList())
    val loanEntries by loans.entries.collectAsState(initial = emptyList())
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
            PersonShare(id, person.name, entries.fold(Money(0)) { sum, it -> sum + Money(it.entry.amountPaise) })
        }

    fun openPerson(id: Long) {
        personId = id
        open(Screen.PERSON)
    }

    fun openPayments(newFilter: PaymentFilter) {
        filter = newFilter
        open(Screen.PAYMENTS)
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
                        openPayments(PaymentFilter(month = month, category = it, onlyUncategorised = it == null))
                    },
                    onSeeAll = { openPayments(PaymentFilter()) },
                    onOpenPeople = { open(Screen.PEOPLE) },
                    onAddCash = { open(Screen.ADD_CASH) },
                    allowedApps = allowedApps,
                    canReadApps = canReadApps,
                    onOpenApps = { open(Screen.APPS) },
                    onDeclineApps = onDeclineApps,
                    backupDue = backupReminder?.let { it < System.currentTimeMillis() } == true,
                    onSnoozeBackup = settings.onSnoozeBackup,
                    onOpenSettingsScreen = { open(Screen.SETTINGS) },
                    onOpenTrends = { open(Screen.TRENDS) }
                )

                Screen.TRENDS -> payments?.let { TrendsScreen(it, firstMonth = month, onBack = ::back) }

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
                    onBack = ::back,
                    onOpenPayment = ::openPayment
                )

                Screen.DETAIL -> {
                    val alerts by remember(paymentId) { repository.alertsFor(paymentId) }
                        .collectAsState(initial = emptyList())
                    PaymentDetailScreen(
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
                    onRepaid = {
                        onPaymentSeen(it.item.id)
                        scope.launch { loans.record(it.item.id, PaymentKind.REPAYMENT, it.person.name) }
                    },
                    onNotRepaid = {
                        onPaymentSeen(it)
                        scope.launch { loans.notARepayment(it) }
                    }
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
                    onBack = ::back,
                    onOpen = ::openPerson,
                    onAddCashLoan = { openLoan(0, PaymentKind.LENT) },
                    onAddFriendBill = { open(Screen.BILL) }
                )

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

                Screen.PERSON -> PersonScreen(
                    person = people.find { it.id == personId },
                    entries = loanEntries.filter { it.entry.personId == personId },
                    onBack = ::back,
                    onOpenPayment = ::openPayment,
                    onRename = { name -> scope.launch { personId = loans.renamePerson(personId, name) } }
                )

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

@Composable
fun TracksssTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenFrame(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                        }
                    }
                },
                actions = actions
            )
        },
        floatingActionButton = floatingActionButton,
        content = content
    )
}
