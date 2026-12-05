package app.wealthwise.core

import java.time.LocalDate
import java.time.YearMonth

/** Where a transaction came from. */
enum class Source { GMAIL, CSV, MANUAL }

/** Money is kept in minor units (cents) to avoid floating point errors. */
data class Money(val minor: Long, val currency: String = "AED") {
    operator fun plus(o: Money) = Money(minor + o.minor, currency)
    fun format(): String {
        val sign = if (minor < 0) "-" else ""
        val abs = kotlin.math.abs(minor)
        val whole = "%,d".format(abs / 100)
        return "$sign$currency $whole.${"%02d".format(abs % 100)}"
    }

    companion object {
        fun zero(currency: String = "AED") = Money(0, currency)
    }
}

/**
 * A transaction as understood by the core logic, before it is stored.
 * Positive amounts are spending; negative amounts are refunds / credits.
 */
data class ParsedTransaction(
    val date: LocalDate,
    val amount: Money,
    val merchant: String,
    val category: String? = null,
    val source: Source,
    val sourceName: String? = null,
    val externalId: String? = null,
    val description: String? = null,
)

data class BudgetStatus(
    val category: String,
    val month: YearMonth,
    val limit: Money,
    val spent: Money,
) {
    val fraction: Double get() = if (limit.minor <= 0) 0.0 else spent.minor.toDouble() / limit.minor
    val level: Level
        get() = when {
            fraction >= 1.0 -> Level.OVER
            fraction >= 0.8 -> Level.WARNING
            else -> Level.OK
        }
    val remaining: Money get() = Money(limit.minor - spent.minor, limit.currency)

    enum class Level { OK, WARNING, OVER }
}
