package app.wealthwise.core

import java.time.LocalDate
import java.time.YearMonth

/** Where a transaction came from. */
enum class Source { GMAIL, CSV, MANUAL }

/**
 * What a transaction does to the user's money.
 *
 * - [SPEND]: normal spending (positive) or income / refund (negative).
 * - [CASH_IN]: money moved into the cash wallet, e.g. an ATM withdrawal. It is not spending:
 *   the cash payments made later from the wallet are the spending, so it is never counted twice.
 * - [DRAWING]: money the owner takes home from the business. Neither a business cost nor income.
 */
enum class TxKind {
    SPEND, CASH_IN, DRAWING;

    companion object {
        fun parse(raw: String?): TxKind? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

/** Which wallet paid: the bank (card / account, from email alerts) or cash in hand. */
enum class Wallet {
    BANK, CASH;

    companion object {
        fun parse(raw: String?): Wallet? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

/** Whose money it is: the household's, or the user's own small business. */
enum class Purpose {
    PERSONAL, BUSINESS;

    companion object {
        fun parse(raw: String?): Purpose? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

/**
 * Money is kept in hundredths (minor units with 2 decimals) to avoid floating point errors,
 * whatever the currency. [format] shows the currency's usual number of decimals.
 */
data class Money(val minor: Long, val currency: String = "AED") {
    operator fun plus(o: Money) = Money(minor + o.minor, currency)
    fun format(): String = format(minor, currency)

    companion object {
        fun zero(currency: String = "AED") = Money(0, currency)

        /** "AED 1,234.50", "JPY 1,235", "-LKR 20.00". */
        fun format(minor: Long, currency: String): String {
            val sign = if (minor < 0) "-" else ""
            val abs = kotlin.math.abs(minor)
            return if (Currencies.decimals(currency) == 0) {
                "$sign$currency ${"%,d".format((abs + 50) / 100)}"
            } else {
                "$sign$currency ${"%,d".format(abs / 100)}.${"%02d".format(abs % 100)}"
            }
        }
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
    /** Null lets the app decide (an ATM withdrawal becomes [TxKind.CASH_IN] when that setting is on). */
    val kind: TxKind? = null,
    val wallet: Wallet = Wallet.BANK,
    /** The connected email account the transaction was synced from. */
    val account: String? = null,
    /** RFC 822 Message-ID, so the same alert sent to two connected inboxes is stored once. */
    val fingerprint: String? = null,
    /** Null lets the app decide (the merchant's rule, otherwise personal). */
    val purpose: Purpose? = null,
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
