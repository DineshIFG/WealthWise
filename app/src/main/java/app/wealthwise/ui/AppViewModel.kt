package app.wealthwise.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.wealthwise.AppContainer
import app.wealthwise.core.BudgetStatus
import app.wealthwise.core.CheckInStreak
import app.wealthwise.core.CashWallet
import app.wealthwise.core.DatedItem
import app.wealthwise.core.LeftToSpend
import app.wealthwise.core.MonthSummary
import app.wealthwise.core.SpendItem
import app.wealthwise.core.Summaries
import app.wealthwise.core.Wallet
import app.wealthwise.core.WeeklyRecap
import app.wealthwise.data.BillEntity
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.EmailAccountEntity
import app.wealthwise.data.GoalEntity
import app.wealthwise.data.GoalWithEntries
import app.wealthwise.data.TransactionEntity
import app.wealthwise.data.toYearMonth
import app.wealthwise.gmail.GmailClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

    /** Null until there is an income to plan with. Goals and bills in other currencies are left out. */
    val leftToSpend: StateFlow<LeftToSpend?> = combine(thisMonth, today, plannedIncome, bills, goals) { s, d, income, b, g ->
        val cur = currency.value
        LeftToSpend.compute(d, s, income, b.filter { it.currency == cur }.map { it.plan }, g.filter { it.goal.currency == cur }.map { it.plan })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val recap: StateFlow<WeeklyRecap?> = combine(transactions, today, currency) { txs, d, cur ->
        WeeklyRecap.build(txs.zip(txs.toItems()) { t, i -> DatedItem(t.date, i) }, WeeklyRecap.weekFor(d), cur)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { repo.ensureSeeded() }
    }

    fun refreshToday() { today.value = LocalDate.now() }

    /** Saves the setup screen: currency, and the optional monthly income and first goal. */
    fun finishSetup(currency: String, incomeMinor: Long, goalName: String, goalMinor: Long) = viewModelScope.launch {
        repo.setCurrency(currency, relabelExisting = false)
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

    fun addManual(date: LocalDate, amountMinor: Long, merchant: String, category: String, currency: String, wallet: Wallet, note: String?) =
        viewModelScope.launch {
            repo.addManual(date, amountMinor, merchant, category, currency, wallet, note)
            c.budgetNotifier.check()
        }

    fun addCash(date: LocalDate, amountMinor: Long, currency: String, note: String?) =
        viewModelScope.launch { repo.addCash(date, amountMinor, currency, note) }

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
        map { SpendItem(it.yearMonth.toYearMonth(), it.category, it.merchant, it.amountMinor, it.currency, it.txKind, it.txWallet) }
}
