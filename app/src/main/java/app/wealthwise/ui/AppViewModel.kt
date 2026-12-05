package app.wealthwise.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.wealthwise.AppContainer
import app.wealthwise.core.BudgetStatus
import app.wealthwise.core.MonthSummary
import app.wealthwise.core.SpendItem
import app.wealthwise.core.Summaries
import app.wealthwise.data.CategoryEntity
import app.wealthwise.data.TransactionEntity
import app.wealthwise.data.toYearMonth
import app.wealthwise.gmail.GmailClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

class AppViewModel(private val c: AppContainer) : ViewModel() {
    private val repo = c.repo

    val month = MutableStateFlow(YearMonth.now())
    val currency: StateFlow<String> = c.settings.currency
    val lastGmailSync: StateFlow<Long> = c.settings.lastGmailSync

    /** Short status line shown in Settings / snackbars. */
    val status = MutableStateFlow<String?>(null)
    val syncing = MutableStateFlow(false)

    val transactions: StateFlow<List<TransactionEntity>> =
        repo.transactions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categories: StateFlow<List<CategoryEntity>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val summary: StateFlow<MonthSummary> = combine(transactions, month) { txs, m ->
        Summaries.month(txs.toItems(), m)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Summaries.month(emptyList(), YearMonth.now()))

    /** Spending totals for the last 6 months ending at the selected month. */
    val trend: StateFlow<List<Pair<YearMonth, Long>>> = combine(transactions, month) { txs, m ->
        val all = txs.toItems()
        (5 downTo 0).map { back -> m.minusMonths(back.toLong()) }.map { ym -> ym to Summaries.month(all, ym).totalMinor }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val budgets: StateFlow<List<BudgetStatus>> = combine(transactions, repo.budgets, month, currency) { txs, b, m, cur ->
        Summaries.budgets(txs.toItems(), m, b.associate { it.category to it.limitMinor }, cur)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch { repo.ensureSeeded() }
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

    fun syncGmail(accessToken: String) = viewModelScope.launch {
        syncing.value = true
        try {
            val r = c.gmailSync.run(accessToken) { status.value = it }
            status.value = "Gmail sync done: ${r.added} new transactions from ${r.scanned} emails"
        } catch (e: GmailClient.AuthExpired) {
            status.value = "Gmail sign-in expired. Tap Connect Gmail again."
        } catch (e: Exception) {
            status.value = "Gmail sync failed: ${e.message}"
        } finally {
            syncing.value = false
        }
    }

    fun updateTransaction(t: TransactionEntity, applyToMerchant: Boolean) =
        viewModelScope.launch { repo.updateTransaction(t, applyToMerchant) }

    fun deleteTransaction(t: TransactionEntity) = viewModelScope.launch { repo.deleteTransaction(t) }

    fun addManual(date: LocalDate, amountMinor: Long, merchant: String, category: String) =
        viewModelScope.launch { repo.addManual(date, amountMinor, merchant, category) }

    fun setBudget(category: String, limitMinor: Long) = viewModelScope.launch { repo.setBudget(category, limitMinor) }

    fun addCategory(name: String) = viewModelScope.launch { if (name.isNotBlank()) repo.addCategory(name) }

    fun setCurrency(code: String) = c.settings.setCurrency(code)

    fun clearStatus() { status.value = null }

    private fun latestMonth(): YearMonth? = transactions.value.maxOfOrNull { it.yearMonth }?.toYearMonth()

    private fun List<TransactionEntity>.toItems() =
        map { SpendItem(it.yearMonth.toYearMonth(), it.category, it.merchant, it.amountMinor) }
}
