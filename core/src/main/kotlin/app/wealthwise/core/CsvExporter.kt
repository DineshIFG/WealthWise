package app.wealthwise.core

import java.math.BigDecimal

/**
 * Writes transactions in exactly the format [CsvImporter] reads (shared with the iOS app),
 * so an export can be re-imported to restore everything:
 * date,amount,currency,merchant,category,source,message_id,description,kind,wallet,email_account,purpose
 *
 * The last four columns were added with the cash wallet, multiple email accounts and business mode.
 * Older app versions ignore them, so a new backup still imports there.
 */
object CsvExporter {
    const val HEADER = "date,amount,currency,merchant,category,source,message_id,description,kind,wallet,email_account,purpose"

    /** Rows are written oldest first. */
    fun write(transactions: List<ParsedTransaction>): String = buildString {
        append(HEADER).append("\r\n")
        transactions.sortedBy { it.date }.forEach { t ->
            append(
                listOf(
                    t.date.toString(),
                    BigDecimal.valueOf(t.amount.minor, 2).toPlainString(),
                    t.amount.currency,
                    t.merchant,
                    t.category.orEmpty(),
                    t.sourceName.orEmpty(),
                    t.externalId.orEmpty(),
                    t.description.orEmpty(),
                    (t.kind ?: TxKind.SPEND).name,
                    t.wallet.name,
                    t.account.orEmpty(),
                    (t.purpose ?: Purpose.PERSONAL).name,
                ).joinToString(",") { quote(it) },
            ).append("\r\n")
        }
    }

    /** RFC 4180: quote fields containing comma, quote, CR or LF; double inner quotes. */
    fun quote(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
