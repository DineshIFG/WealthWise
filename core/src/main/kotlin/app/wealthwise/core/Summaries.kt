package app.wealthwise.core

import java.time.YearMonth

/** A stored transaction as the summary logic sees it. */
data class SpendItem(
    val month: YearMonth,
    val category: String,
    val merchant: String,
    val amountMinor: Long,
    val currency: String = "AED",
    val kind: TxKind = TxKind.SPEND,
    val wallet: Wallet = Wallet.BANK,
    val purpose: Purpose = Purpose.PERSONAL,
)

data class MonthSummary(
    val month: YearMonth,
    /** Spending only (positive amounts), in the summary currency. Money moved to cash is not spending. */
    val totalMinor: Long,
    /** Income and refunds, as a positive number, plus what the business earned after its costs. */
    val incomeMinor: Long,
    val byCategory: List<Pair<String, Long>>,
    val topMerchants: List<Pair<String, Long>>,
    /** Money moved into the cash wallet this month (ATM withdrawals, cash added). */
    val cashInMinor: Long = 0,
    /** Spending paid with cash this month (already part of [totalMinor]). */
    val cashSpentMinor: Long = 0,
    /** Spending in other currencies, which is left out of the totals above (no exchange rates offline). */
    val otherCurrencies: List<Pair<String, Long>> = emptyList(),
)

object Summaries {
    /**
     * Summary of one month for the household. Business costs are not household spending: the business only
     * adds its profit (or takes away its loss) as income. With [currency], only transactions in that currency are totalled and
     * spending in other currencies is listed in [MonthSummary.otherCurrencies].
     */
    fun month(items: List<SpendItem>, month: YearMonth, currency: String? = null, topN: Int = 5): MonthSummary {
        val inMonthAll = items.filter { it.month == month }
        val inMonth = if (currency == null) inMonthAll else inMonthAll.filter { it.currency == currency }
        val (personal, business) = inMonth.partition { it.purpose == Purpose.PERSONAL }
        val spend = personal.filter { it.kind == TxKind.SPEND }
        val profit = -business.filter { it.kind == TxKind.SPEND }.sumOf { it.amountMinor }
        return MonthSummary(
            month = month,
            totalMinor = spend.filter { it.amountMinor > 0 }.sumOf { it.amountMinor },
            incomeMinor = profit - spend.filter { it.amountMinor < 0 }.sumOf { it.amountMinor },
            byCategory = spend.groupBy { it.category }
                .mapValues { (_, v) -> v.sumOf { it.amountMinor } }
                .filterValues { it > 0 }
                .toList().sortedByDescending { it.second },
            topMerchants = spend.filter { it.amountMinor > 0 }.groupBy { it.merchant }
                .mapValues { (_, v) -> v.sumOf { it.amountMinor } }
                .toList().sortedByDescending { it.second }.take(topN),
            cashInMinor = personal.filter { it.kind == TxKind.CASH_IN }.sumOf { it.amountMinor },
            cashSpentMinor = spend.filter { it.wallet == Wallet.CASH && it.amountMinor > 0 }.sumOf { it.amountMinor },
            otherCurrencies = if (currency == null) emptyList() else inMonthAll
                .filter { it.currency != currency && it.kind == TxKind.SPEND && it.purpose == Purpose.PERSONAL && it.amountMinor > 0 }
                .groupBy { it.currency }
                .mapValues { (_, v) -> v.sumOf { it.amountMinor } }
                .toList().sortedByDescending { it.second },
        )
    }

    fun budgets(
        items: List<SpendItem>,
        month: YearMonth,
        limits: Map<String, Long>,
        currency: String,
    ): List<BudgetStatus> {
        val spent = items
            .filter { it.month == month && it.kind == TxKind.SPEND && it.purpose == Purpose.PERSONAL && it.currency == currency }
            .groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amountMinor } }
        return limits.map { (cat, limit) ->
            BudgetStatus(cat, month, Money(limit, currency), Money(spent[cat] ?: 0, currency))
        }.sortedByDescending { it.fraction }
    }
}

/**
 * The cash wallet: money moved into cash (ATM withdrawals, cash added by hand) minus cash payments.
 * Cash refunds (negative cash spending) go back into the wallet.
 * The household and the business each have their own cash; cash taken home moves from one to the other.
 */
object CashWallet {
    /** Cash in hand per currency, over all time. */
    fun balances(items: List<SpendItem>, purpose: Purpose = Purpose.PERSONAL): Map<String, Long> {
        val out = linkedMapOf<String, Long>()
        for (i in items) {
            val delta = delta(i, purpose) ?: continue
            out[i.currency] = (out[i.currency] ?: 0L) + delta
        }
        return out
    }

    fun balance(items: List<SpendItem>, currency: String, purpose: Purpose = Purpose.PERSONAL): Long =
        balances(items, purpose)[currency] ?: 0L

    /** True once the user has any cash activity (so the wallet card is worth showing). */
    fun hasActivity(items: List<SpendItem>): Boolean = items.any { delta(it, Purpose.PERSONAL) != null }

    /** What [i] does to that cash, or null when it has nothing to do with it. */
    private fun delta(i: SpendItem, purpose: Purpose): Long? = when {
        i.kind == TxKind.DRAWING ->
            if (i.wallet != Wallet.CASH) null else if (purpose == Purpose.PERSONAL) i.amountMinor else -i.amountMinor
        i.purpose != purpose -> null
        i.kind == TxKind.CASH_IN -> i.amountMinor
        i.wallet == Wallet.CASH -> -i.amountMinor
        else -> null
    }
}

/** How ATM withdrawals are treated. */
object CashRules {
    const val CASH_WITHDRAWAL = "Cash withdrawal"
    const val CASH_ADDED_MERCHANT = "Cash added"

    /**
     * The kind to store. An explicit kind (from a backup file, or set by the user) wins.
     * Otherwise a bank withdrawal (category [CASH_WITHDRAWAL], positive amount) becomes
     * [TxKind.CASH_IN] when [treatAtmAsCash] is on, and [TxKind.SPEND] when it is off.
     */
    fun resolveKind(explicit: TxKind?, category: String, amountMinor: Long, wallet: Wallet, treatAtmAsCash: Boolean): TxKind {
        if (explicit != null) return explicit
        return if (treatAtmAsCash && isBankWithdrawal(category, amountMinor, wallet)) TxKind.CASH_IN else TxKind.SPEND
    }

    fun isBankWithdrawal(category: String, amountMinor: Long, wallet: Wallet): Boolean =
        category == CASH_WITHDRAWAL && amountMinor > 0 && wallet == Wallet.BANK
}
