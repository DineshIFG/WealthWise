package app.wealthwise.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** How the user earns, chosen at setup. It decides how "left to spend" is worked out and what Home shows. */
enum class IncomeType(val label: String, val hint: String) {
    MONTHLY("Monthly salary", "One income a month"),
    DAILY("Daily income", "A different amount each day, for example wages, driving or tips"),
    BUSINESS("Small business", "A shop, food stall, salon or anything you sell");

    companion object {
        fun parse(raw: String?): IncomeType = entries.firstOrNull { it.name == raw } ?: MONTHLY
    }
}

object Business {
    const val SALES = "Sales"
    const val STOCK = "Stock & supplies"
    const val WAGES = "Wages"

    /** Added to the category list when the user turns on business mode. */
    val CATEGORIES = listOf(SALES, STOCK, WAGES)

    const val DRAWING_MERCHANT = "Taken home"
    const val DRAWING_CATEGORY = "Transfers"
    const val COUNT_MERCHANT = "Cash count difference"
}

/** The household's income on an average day of the last [days] days. */
data class AverageDay(val perDayMinor: Long, val days: Int) {
    companion object {
        private const val WINDOW = 30L
        private const val MIN_DAYS = 7L

        /**
         * Personal income plus business profit over the last 30 days (or since the first one), today left out
         * because it is not over. Days without income count too. Null with less than a week to go on.
         */
        fun of(items: List<DatedItem>, today: LocalDate, currency: String): AverageDay? {
            val income = items.filter { (_, i) ->
                i.kind == TxKind.SPEND && i.currency == currency && (i.purpose == Purpose.BUSINESS || i.amountMinor < 0)
            }
            val first = income.minOfOrNull { it.date } ?: return null
            val start = maxOf(first, today.minusDays(WINDOW))
            val days = ChronoUnit.DAYS.between(start, today)
            if (days < MIN_DAYS) return null
            val net = -income.filter { it.date >= start && it.date < today }.sumOf { it.item.amountMinor }
            return AverageDay((net / days).coerceAtLeast(0), days.toInt())
        }
    }
}

/** Income, costs and profit of the business over some days. Money counts on the day it is received or paid. */
data class BusinessReport(
    val start: LocalDate,
    val end: LocalDate,
    val incomeMinor: Long,
    val costMinor: Long,
    /** Money the owner took home. Not a cost. */
    val drawnMinor: Long,
    /** Profit of each day. */
    val byDay: List<Pair<LocalDate, Long>>,
    val costsByCategory: List<Pair<String, Long>>,
    /** Profit of the period before, or null when nothing was recorded in it. */
    val previousProfitMinor: Long?,
) {
    val profitMinor: Long get() = incomeMinor - costMinor

    /** The day with the highest profit, or null when no day made one. */
    val bestDay: Pair<LocalDate, Long>? get() = byDay.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    val isEmpty: Boolean get() = incomeMinor == 0L && costMinor == 0L && drawnMinor == 0L

    companion object {
        fun build(items: List<DatedItem>, start: LocalDate, end: LocalDate, currency: String, previousStart: LocalDate? = null): BusinessReport {
            val all = items.filter { it.item.currency == currency }
            val money = all.filter { it.item.purpose == Purpose.BUSINESS && it.item.kind == TxKind.SPEND }
            val now = money.filter { it.date in start..end }
            val before = previousStart?.let { p -> money.filter { it.date >= p && it.date < start } }.orEmpty()
            val profitByDay = now.groupBy { it.date }.mapValues { (_, v) -> -v.sumOf { it.item.amountMinor } }
            return BusinessReport(
                start = start,
                end = end,
                incomeMinor = -now.filter { it.item.amountMinor < 0 }.sumOf { it.item.amountMinor },
                costMinor = now.filter { it.item.amountMinor > 0 }.sumOf { it.item.amountMinor },
                drawnMinor = all.filter { it.item.kind == TxKind.DRAWING && it.date in start..end }.sumOf { it.item.amountMinor },
                byDay = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.map { it to (profitByDay[it] ?: 0L) }.toList(),
                costsByCategory = now.filter { it.item.amountMinor > 0 }.groupBy { it.item.category }
                    .mapValues { (_, v) -> v.sumOf { it.item.amountMinor } }.toList().sortedByDescending { it.second },
                previousProfitMinor = if (before.isEmpty()) null else -before.sumOf { it.item.amountMinor },
            )
        }

        fun week(items: List<DatedItem>, monday: LocalDate, currency: String) =
            build(items, monday, monday.plusDays(6), currency, monday.minusWeeks(1))

        fun month(items: List<DatedItem>, month: YearMonth, currency: String) =
            build(items, month.atDay(1), month.atEndOfMonth(), currency, month.minusMonths(1).atDay(1))
    }
}

/** What happened between the user and someone in the credit book. */
enum class CreditAction(val label: String) {
    /** The user gave goods, work or a loan: they owe the user more. */
    GAVE("I gave"),
    THEY_PAID("They paid me"),
    /** The user got goods, work or a loan: the user owes them more. */
    TOOK("I took"),
    I_PAID("I paid them");

    /** On the balance: positive = they owe the user. */
    fun signed(amountMinor: Long): Long = if (this == GAVE || this == I_PAID) amountMinor else -amountMinor

    /** True when the entry adds to a debt, false when it pays one back. */
    val isNewDebt: Boolean get() = this == GAVE || this == TOOK

    companion object {
        /** What the user most likely wants to add next. */
        fun suggested(balanceMinor: Long): CreditAction = if (balanceMinor > 0) THEY_PAID else if (balanceMinor < 0) I_PAID else GAVE
    }
}

/**
 * What a credit book entry does to the user's own money, so cash and profit stay right.
 *
 * Goods given or taken on credit move no money. When they are paid it is income or a cost. Lent and borrowed
 * money moves cash without being either. The bank balance is not tracked, so a loan through the bank records nothing.
 */
object CreditMoney {
    data class Effect(val kind: TxKind, val amountMinor: Long)

    /** [loan] = money was lent, not goods or work. Null [wallet] = the user chose not to record it. */
    fun effect(action: CreditAction, amountMinor: Long, loan: Boolean, wallet: Wallet?): Effect? {
        if (wallet == null) return null
        val moneyIn = action == CreditAction.THEY_PAID || action == CreditAction.TOOK
        return when {
            loan -> if (wallet == Wallet.CASH) Effect(TxKind.CASH_IN, if (moneyIn) amountMinor else -amountMinor) else null
            action.isNewDebt -> null
            else -> Effect(TxKind.SPEND, if (moneyIn) -amountMinor else amountMinor)
        }
    }
}
