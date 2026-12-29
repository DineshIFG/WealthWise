package app.wealthwise.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.wealthwise.AppContainer
import app.wealthwise.core.AverageDay
import app.wealthwise.core.BudgetStatus
import app.wealthwise.core.Business
import app.wealthwise.core.CreditAction
import app.wealthwise.core.IncomeType
import app.wealthwise.core.Purpose
import app.wealthwise.core.TxKind
import app.wealthwise.core.CheckInStreak
import app.wealthwise.core.CashWallet
import app.wealthwise.core.Categorizer
import app.wealthwise.core.DatedItem
import app.wealthwise.core.LeftToSpend
import app.wealthwise.core.MonthSummary
import app.wealthwise.core.Summaries
import app.wealthwise.core.Wallet
import app.wealthwise.core.WeeklyRecap
import app.wealthwise.data.BillEntity
import app.wealthwise.data.CreditAccount
import app.wealthwise.data.CreditEntryEntity
import app.wealthwise.data.CreditPersonEntity
import app.wealthwise.data.DayCloseEntity
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.EmailAccountEntity
import app.wealthwise.data.GoalEntity
import app.wealthwise.data.GoalWithEntries
import app.wealthwise.data.TransactionEntity
import app.wealthwise.data.toItem
import app.wealthwise.data.toYearMonth
import app.wealthwise.gmail.GmailClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

class AppViewModel(private val c: AppContainer) : ViewModel() {
    private val repo = c.repo

    val month = MutableStateFlow(YearMonth.now())
    val currency: StateFlow<String> = c.settings.currency
    val treatAtmAsCash: StateFlow<Boolean> = c.settings.treatAtmAsCash
    val budgetAlerts: StateFlow<Boolean> = c.settings.budgetAlerts

    /** Short status line shown in Settings / snackbars. */
    val status = MutableStateFlow<String?>(null)
    val syncing = MutableStateFlow(false)

    val transactions: StateFlow<List<TransactionEntity>> =
        repo.transactions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categories: StateFlow<List<CategoryEntity>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val emailAccounts: StateFlow<List<EmailAccountEntity>> =
        repo.emailAccounts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val summary: StateFlow<MonthSummary> = combine(transactions, month, currency) { txs, m, cur ->
        Summaries.month(txs.toItems(), m, cur)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Summaries.month(emptyList(), YearMonth.now()))

    /** Spending totals for the last 6 months ending at the selected month. */
    val trend: StateFlow<List<Pair<YearMonth, Long>>> = combine(transactions, month, currency) { txs, m, cur ->
        val all = txs.toItems()
        (5 downTo 0).map { back -> m.minusMonths(back.toLong()) }.map { ym -> ym to Summaries.month(all, ym, cur).totalMinor }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val budgets: StateFlow<List<BudgetStatus>> = combine(transactions, repo.budgets, month, currency) { txs, b, m, cur ->
        Summaries.budgets(txs.toItems(), m, b.associate { it.category to it.limitMinor }, cur)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Cash in hand per currency (withdrawals and cash added, minus cash payments). Null when there is no cash activity. */
    val cashBalances: StateFlow<Map<String, Long>?> = combine(transactions, currency) { txs, cur ->
        val items = txs.toItems()
        if (!CashWallet.hasActivity(items)) null
        else CashWallet.balances(items).toMutableMap().also { if (cur !in it) it[cur] = 0L }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // --- Planning ---

    val setupDone: StateFlow<Boolean> = c.settings.setupDone
    val plannedIncome: StateFlow<Long> = c.settings.plannedIncomeMinor
    val streak: StateFlow<CheckInStreak> = c.settings.streak
    val checkInReminder: StateFlow<Boolean> = c.settings.checkInReminder
    val billReminders: StateFlow<Boolean> = c.settings.billReminders
    val weeklyRecapReminder: StateFlow<Boolean> = c.settings.weeklyRecap

    /** Refreshed each time the app comes to the foreground, so the screens are right after midnight. */
    val today = MutableStateFlow(LocalDate.now())

    val goals: StateFlow<List<GoalWithEntries>> = repo.goals.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val bills: StateFlow<List<BillEntity>> = repo.bills.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** This month's summary, whatever month the screens show. */
    private val thisMonth = combine(transactions, today, currency) { txs, d, cur -> Summaries.month(txs.toItems(), YearMonth.from(d), cur) }

    val incomeType: StateFlow<IncomeType> = c.settings.incomeType

    /** Every transaction with its day, as the reports and the recap need it. */
    val dated: StateFlow<List<DatedItem>> = repo.transactions.map { txs -> txs.map { DatedItem(it.date, it.toItem()) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The average day of people without a fixed income; null for a salary, or in the first week. */
    val averageDay: StateFlow<AverageDay?> = combine(dated, today, currency, incomeType) { items, d, cur, type ->
        if (type == IncomeType.MONTHLY) null else AverageDay.of(items, d, cur)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Null until there is an income to plan with. Goals and bills in other currencies are left out, and so are
     * business bills once the average day has had a month to include them as costs.
     */
    val leftToSpend: StateFlow<LeftToSpend?> = combine(
        combine(thisMonth, today) { s, d -> s to d }, plannedIncome, bills, goals, averageDay,
    ) { (s, d), income, b, g, average ->
        val cur = currency.value
        val monthKnown = average != null && average.days >= 30
        LeftToSpend.compute(
            d, s, income, b.filter { it.currency == cur && !(it.isBusiness && monthKnown) }.map { it.plan },
            g.filter { it.goal.currency == cur }.map { it.plan }, average,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val recap: StateFlow<WeeklyRecap?> = combine(dated, today, currency) { items, d, cur ->
        WeeklyRecap.build(items, WeeklyRecap.weekFor(d), cur)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // --- Business ---

    /** Cash in the shop, kept apart from the household's. */
    val businessCash: StateFlow<Long> = combine(dated, currency) { items, cur ->
        CashWallet.balance(items.map { it.item }, cur, Purpose.BUSINESS)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    val lastDayClose: StateFlow<DayCloseEntity?> = repo.lastDayClose.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val credit: StateFlow<List<CreditAccount>> = repo.credit.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setIncomeType(type: IncomeType) = viewModelScope.launch { repo.setIncomeType(type) }

    /** [amountMinor] is positive; income is stored as a negative amount. */
    fun addIncome(date: LocalDate, amountMinor: Long, from: String, currency: String, wallet: Wallet, purpose: Purpose) = viewModelScope.launch {
        val category = if (purpose == Purpose.BUSINESS) Business.SALES else Categorizer.INCOME
        repo.addManual(date, -amountMinor, from.ifBlank { category }, category, currency, wallet, purpose = purpose)
    }

    /** Money the owner takes out of the business for the household. */
    fun takeHome(date: LocalDate, amountMinor: Long, wallet: Wallet) = viewModelScope.launch {
        repo.addManual(date, amountMinor, Business.DRAWING_MERCHANT, Business.DRAWING_CATEGORY, currency.value, wallet, purpose = Purpose.BUSINESS, kind = TxKind.DRAWING)
    }

    /** Counting the cash also counts as today's check-in. */
    fun closeDay(countedMinor: Long) = viewModelScope.launch {
        refreshToday()
        repo.closeDay(today.value, currency.value, countedMinor)
        c.settings.checkIn(today.value)
    }

    fun addCredit(person: CreditPersonEntity, action: CreditAction, date: LocalDate, amountMinor: Long, loan: Boolean, wallet: Wallet?, note: String?) =
        viewModelScope.launch {
            val purpose = if (incomeType.value == IncomeType.BUSINESS) Purpose.BUSINESS else Purpose.PERSONAL
            repo.addCredit(person, action, date, amountMinor, loan, wallet, note, purpose)
        }
    fun updateCreditPerson(p: CreditPersonEntity) = viewModelScope.launch { repo.updateCreditPerson(p) }
    fun deleteCreditEntry(e: CreditEntryEntity) = viewModelScope.launch { repo.deleteCreditEntry(e) }
    fun deleteCreditPerson(id: Long) = viewModelScope.launch { repo.deleteCreditPerson(id) }

    init {
        viewModelScope.launch { repo.ensureSeeded() }
    }

    fun refreshToday() { today.value = LocalDate.now() }

    /** Saves the setup screen: currency, and the optional monthly income and first goal. */
    fun finishSetup(currency: String, type: IncomeType, incomeMinor: Long, goalName: String, goalMinor: Long) = viewModelScope.launch {
        repo.setCurrency(currency, relabelExisting = false)
        repo.setIncomeType(type)
        if (incomeMinor > 0) c.settings.setPlannedIncome(incomeMinor)
        if (goalName.isNotBlank() && goalMinor > 0) {
            repo.saveGoal(GoalEntity(name = goalName.trim(), targetMinor = goalMinor, currency = c.settings.currency.value, createdAt = System.currentTimeMillis()))
        }
        c.settings.finishSetup()
    }

    fun setPlannedIncome(minor: Long) = c.settings.setPlannedIncome(minor)

    fun checkIn() { refreshToday(); c.settings.checkIn(today.value) }

    fun setCheckInReminder(on: Boolean) = c.settings.setCheckInReminder(on)
    fun setBillReminders(on: Boolean) = c.settings.setBillReminders(on)
    fun setWeeklyRecapReminder(on: Boolean) = c.settings.setWeeklyRecap(on)

    fun saveGoal(goal: GoalEntity) = viewModelScope.launch { repo.saveGoal(goal) }
    fun addToGoal(goalId: Long, amountMinor: Long) = viewModelScope.launch { repo.addToGoal(goalId, LocalDate.now(), amountMinor) }
    fun deleteGoal(id: Long) = viewModelScope.launch { repo.deleteGoal(id) }

    fun saveBill(bill: BillEntity) = viewModelScope.launch { repo.saveBill(bill) }
    fun deleteBill(id: Long) = viewModelScope.launch { repo.deleteBill(id) }
    fun payBill(bill: BillEntity, recordFrom: Wallet?) = viewModelScope.launch {
        repo.payBill(bill, LocalDate.now(), recordFrom)
        if (recordFrom != null) c.budgetNotifier.check()
    }

    fun previousMonth() { month.value = month.value.minusMonths(1) }
    fun nextMonth() { if (month.value < YearMonth.now()) month.value = month.value.plusMonths(1) }

    fun importCsv(text: String) = viewModelScope.launch {
        val r = runCatching { repo.importCsv(text) }
        status.value = r.fold(
            onSuccess = { res ->
                buildString {
                    append("Imported ${res.added} transactions")
                    if (res.duplicates > 0) append(", skipped ${res.duplicates} already in the app")
                    if (res.errors.isNotEmpty()) append(". ${res.errors.size} lines could not be read")
                }
            },
            onFailure = { "Import failed: ${it.message}" },
        )
        r.getOrNull()?.let { latestMonth()?.let { m -> month.value = m } }
    }

    // --- Email accounts ---

    /** After the user picked an inbox and Google gave a token: save the inbox and run its first sync. */
    fun connectAccount(email: String, accessToken: String) = viewModelScope.launch {
        syncing.value = true
        try {
            val (actual, r) = c.gmailSync.connect(email, accessToken) { status.value = it }
            status.value = "Connected $actual: ${r.added} new transactions from ${r.scanned} emails"
        } catch (e: Exception) {
            status.value = "Could not connect $email: ${e.message}"
        } finally {
            syncing.value = false
        }
    }

    /** Sync one inbox with a fresh token (Reconnect button). */
    fun syncAccount(email: String, accessToken: String) = viewModelScope.launch {
        syncing.value = true
        try {
            val r = c.gmailSync.syncAccount(email, accessToken) { status.value = it }
            status.value = "$email: ${r.added} new transactions from ${r.scanned} emails"
        } catch (e: GmailClient.AuthExpired) {
            repo.setNeedsSignIn(email, true)
            status.value = "$email: sign-in expired. Tap Reconnect."
        } catch (e: Exception) {
            status.value = "$email: sync failed: ${e.message}"
        } finally {
            syncing.value = false
        }
    }

    /** "Sync all now": every inbox, no sign-in screens. Inboxes that need one are flagged in Settings. */
    fun syncAll(context: Context) = runAllSync(context, minAgeMillis = 0L, quiet = false)

    /** Called when the app comes to the foreground: quiet sync of inboxes not synced in the last 15 minutes. */
    fun autoSync(context: Context) = runAllSync(context, minAgeMillis = 15 * 60_000L, quiet = true)

    private fun runAllSync(context: Context, minAgeMillis: Long, quiet: Boolean) {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            try {
                val r = c.gmailSync.syncAllSilently(context.applicationContext, minAgeMillis) { if (!quiet) status.value = it }
                    ?: return@launch
                val msg = buildList {
                    if (r.added > 0 || !quiet) add("${r.added} new transactions from ${r.synced.size} inbox${if (r.synced.size == 1) "" else "es"}")
                    if (r.needsSignIn.isNotEmpty()) add("sign in again: ${r.needsSignIn.joinToString()}")
                    if (r.failed.isNotEmpty() && !quiet) add("failed: ${r.failed.joinToString()}")
                }
                if (msg.isNotEmpty()) status.value = msg.joinToString(" · ").replaceFirstChar { it.uppercase() }
            } catch (e: Exception) {
                // Offline or a temporary Google error: stay quiet on auto sync, the next open or background run retries.
                if (!quiet) status.value = "Sync failed: ${e.message}"
            } finally {
                syncing.value = false
            }
        }
    }

    fun removeAccount(context: Context, email: String, deleteTransactions: Boolean) = viewModelScope.launch {
        val deleted = c.gmailSync.disconnect(context.applicationContext, email, deleteTransactions)
        status.value = if (deleteTransactions) "Removed $email and $deleted of its transactions" else "Removed $email. Its transactions are kept."
    }

    // --- Settings ---

    fun setTreatAtmAsCash(on: Boolean) = viewModelScope.launch { repo.setTreatAtmAsCash(on) }

    suspend fun countInCurrency(code: String) = repo.countInCurrency(code)

    fun setCurrency(code: String, relabelExisting: Boolean) = viewModelScope.launch {
        repo.setCurrency(code, relabelExisting)
        status.value = "Currency set to ${currency.value}"
    }

    /** Writes every transaction as CSV to [uri] (from the system "Save as" picker). */
    fun exportCsv(context: Context, uri: Uri) = viewModelScope.launch {
        status.value = try {
            val (csv, count) = repo.exportCsv()
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            }
            "Exported $count transactions"
        } catch (e: Exception) {
            "Export failed: ${e.message}"
        }
    }

    // --- Transactions ---

    fun updateTransaction(t: TransactionEntity, applyToMerchant: Boolean) =
        viewModelScope.launch { repo.updateTransaction(t, applyToMerchant) }

    fun deleteTransaction(t: TransactionEntity) = viewModelScope.launch { repo.deleteTransaction(t) }

    fun addManual(date: LocalDate, amountMinor: Long, merchant: String, category: String, currency: String, wallet: Wallet, note: String?, purpose: Purpose) =
        viewModelScope.launch {
            repo.addManual(date, amountMinor, merchant, category, currency, wallet, note, purpose)
            c.budgetNotifier.check()
        }

    fun addCash(date: LocalDate, amountMinor: Long, currency: String, note: String?, purpose: Purpose = Purpose.PERSONAL) =
        viewModelScope.launch { repo.addCash(date, amountMinor, currency, note, purpose) }

    /** The user sees the bar right away, so thresholds already reached are marked as shown, not notified. */
    fun setBudget(category: String, limitMinor: Long) = viewModelScope.launch {
        repo.setBudget(category, limitMinor)
        c.budgetNotifier.check(silent = true)
    }

    fun setBudgetAlerts(on: Boolean) {
        c.settings.setBudgetAlerts(on)
        if (on) viewModelScope.launch { c.budgetNotifier.check() }
    }

    /** After notification permission was granted: post anything that came due while it was off. */
    fun checkBudgetAlerts() = viewModelScope.launch { c.budgetNotifier.check() }

    fun addCategory(name: String) = viewModelScope.launch { if (name.isNotBlank()) repo.addCategory(name) }

    fun clearStatus() { status.value = null }

    private fun latestMonth(): YearMonth? = transactions.value.maxOfOrNull { it.yearMonth }?.toYearMonth()

    private fun List<TransactionEntity>.toItems() =
        map { it.toItem() }
}
