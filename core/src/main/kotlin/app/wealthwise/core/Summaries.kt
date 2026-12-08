package app.wealthwise.core

import java.time.YearMonth

/** A stored transaction as the summary logic sees it. */
data class SpendItem(val month: YearMonth, val category: String, val merchant: String, val amountMinor: Long)

data class MonthSummary(
    val month: YearMonth,
    /** Spending only (positive amounts). */
    val totalMinor: Long,
    /** Income and refunds, as a positive number. */
    val incomeMinor: Long,
    val byCategory: List<Pair<String, Long>>,
    val topMerchants: List<Pair<String, Long>>,
)

object Summaries {
    /** Spending totals leave out [Categorizer.NON_SPENDING] items such as credit card bill payments. */
    fun month(items: List<SpendItem>, month: YearMonth, topN: Int = 5): MonthSummary {
        val inMonth = items.filter { it.month == month && Categorizer.countsAsSpending(it.category) }
        return MonthSummary(
            month = month,
            totalMinor = inMonth.filter { it.amountMinor > 0 }.sumOf { it.amountMinor },
            incomeMinor = -inMonth.filter { it.amountMinor < 0 }.sumOf { it.amountMinor },
            byCategory = inMonth.groupBy { it.category }
                .mapValues { (_, v) -> v.sumOf { it.amountMinor } }
                .filterValues { it > 0 }
                .toList().sortedByDescending { it.second },
            topMerchants = inMonth.filter { it.amountMinor > 0 }.groupBy { it.merchant }
                .mapValues { (_, v) -> v.sumOf { it.amountMinor } }
                .toList().sortedByDescending { it.second }.take(topN),
        )
    }

    fun budgets(
        items: List<SpendItem>,
        month: YearMonth,
        limits: Map<String, Long>,
        currency: String,
    ): List<BudgetStatus> {
        val spent = items.filter { it.month == month }.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amountMinor } }
        return limits.map { (cat, limit) ->
            BudgetStatus(cat, month, Money(limit, currency), Money(spent[cat] ?: 0, currency))
        }.sortedByDescending { it.fraction }
    }
}
