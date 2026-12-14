package app.wealthwise.core

import java.time.YearMonth

/**
 * When to tell the user that a category's monthly budget is nearly used up or exceeded.
 *
 * The app checks after each Gmail sync and after each payment added by hand. Each threshold fires
 * at most once per category per month: the keys of alerts already shown are kept by the app and
 * passed back in as `sent`. Mirrored in ios/WealthWiseCore (BudgetAlerts.swift): change both.
 */
object BudgetAlerts {
    enum class Threshold(val percent: Int) { NEAR(80), OVER(100) }

    data class Alert(
        val category: String,
        val month: YearMonth,
        val threshold: Threshold,
        val spent: Money,
        val limit: Money,
    ) {
        /** Whole percent of the limit used, rounded down. */
        val percentUsed: Long get() = if (limit.minor <= 0) 0 else spent.minor * 100 / limit.minor

        val title: String
            get() = when (threshold) {
                Threshold.NEAR -> "$category budget at $percentUsed%"
                Threshold.OVER -> "$category budget exceeded"
            }

        /** Only the category's own totals: no merchants, emails or account names. */
        val body: String
            get() = when (threshold) {
                Threshold.NEAR ->
                    "${spent.format()} of ${limit.format()} spent this month. ${Money.format(limit.minor - spent.minor, limit.currency)} left."
                Threshold.OVER ->
                    "${spent.format()} spent of ${limit.format()} this month. Over by ${Money.format(spent.minor - limit.minor, limit.currency)}."
            }
    }

    /** What to show now, and the keys to add to the sent set (including thresholds skipped over). */
    data class Check(val alerts: List<Alert>, val newKeys: Set<String>)

    /** Lock-screen text, which says nothing about amounts or categories. */
    const val PUBLIC_TITLE = "Budget alert"
    const val PUBLIC_BODY = "Open WealthWise to see your budgets."

    fun key(month: YearMonth, category: String, threshold: Threshold): String = "$month|${threshold.percent}|$category"

    /** True when [spent] is at least [threshold] percent of [limit] (exact integer maths, no rounding). */
    fun reached(spentMinor: Long, limitMinor: Long, threshold: Threshold): Boolean =
        limitMinor > 0 && spentMinor * 100 >= limitMinor * threshold.percent

    /**
     * The alerts due for [statuses] (one month, the app currency). Per category only the highest
     * threshold reached is shown: jumping from 50% to 120% gives one "exceeded" alert, not two.
     * Categories without a limit and thresholds already in [sent] are skipped.
     */
    fun check(statuses: List<BudgetStatus>, sent: Set<String>): Check {
        val alerts = mutableListOf<Alert>()
        val keys = linkedSetOf<String>()
        for (s in statuses) {
            val reachedNow = Threshold.entries.filter { reached(s.spent.minor, s.limit.minor, it) }
            val top = reachedNow.lastOrNull() ?: continue
            val unsent = reachedNow.map { key(s.month, s.category, it) }.filter { it !in sent }
            if (unsent.isEmpty()) continue
            keys += unsent
            if (key(s.month, s.category, top) !in sent) {
                alerts += Alert(s.category, s.month, top, s.spent, s.limit)
            }
        }
        return Check(alerts, keys)
    }

    /** Keeps only the keys of [month], so the stored set does not grow forever. */
    fun keepMonth(sent: Set<String>, month: YearMonth): Set<String> = sent.filterTo(linkedSetOf()) { it.startsWith("$month|") }
}
