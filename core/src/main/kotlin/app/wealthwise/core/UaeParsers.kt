package app.wealthwise.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val AED_AMOUNT = Regex("""AED\s?\(?([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")

private fun firstAed(text: String, after: Regex? = null): Long? {
    val m = if (after != null) {
        val start = after.find(text)?.range?.last ?: return null
        AED_AMOUNT.find(text, start)
    } else AED_AMOUNT.find(text)
    return m?.groupValues?.get(1)?.let(AmountParser::toMinor)
}

/**
 * Emirates NBD emails (alert@, ATMBanking@, OnlineBanking@, CardPayment@).
 *
 * - Credit card bill payments arrive as three emails (alert@ debit, OnlineBanking@ "Credit card payment",
 *   CardPayment@ "Thank you for your Credit Card bill payment"). Only the CardPayment@ one is kept, because it
 *   also comes when the bill is paid from elsewhere. It is stored as [TxKind.TRANSFER] in
 *   [Categorizer.CARD_PAYMENT]: listed, but left out of spending totals, so card purchases are not counted twice.
 * - OnlineBanking@ "Local Bank Transfer" / "DirectRemit" emails repeat alert@ debits, so they are ignored.
 * - Payments made with the credit card (e.g. du) from OnlineBanking@ are kept as spending.
 */
class EmiratesNbdParser : EmailTransactionParser {
    override fun matches(email: EmailMessage) = email.from.lowercase().contains("emiratesnbd.com")

    override fun parse(email: EmailMessage): ParsedTransaction? {
        val from = email.from.lowercase()
        val text = "${email.subject}\n${email.body}"
        val lower = text.lowercase()
        return when {
            from.contains("cardpayment@") -> parseCardBillPayment(email, text)
            from.contains("statement@") -> null
            from.contains("alert@") -> parseAlert(email, text, lower)
            from.contains("atmbanking@") -> parseAtm(email, text)
            from.contains("onlinebanking@") -> parseOnline(email, text, lower)
            else -> null
        }
    }

    private fun parseAlert(email: EmailMessage, text: String, lower: String): ParsedTransaction? {
        if (lower.contains("towards payment of your credit card")) return null // card bill payment: CardPayment@ email is kept
        val amount = firstAed(text) ?: return null
        val credited = lower.contains("has been credited")
        val (merchant, category) = when {
            credited && lower.contains("salary") -> "Salary" to Categorizer.INCOME
            credited -> "Instant transfer in" to Categorizer.INCOME
            lower.contains("directremit") -> "DirectRemit to Sri Lanka" to Categorizer.REMITTANCE
            lower.contains("telegraphic") || lower.contains("local bank transfer") -> "Local bank transfer" to "Transfers"
            lower.contains("deducted") || lower.contains("debited") -> "Account debit" to null
            else -> return null
        }
        return tx(email, if (credited) -amount else amount, merchant, category, "Emirates NBD alert")
    }

    private val cardPaymentRe = Regex(
        """(?i)Payment of\s*\*?\s*AED\s?([0-9][0-9,]*(?:\.[0-9]{1,2})?)\*?\s+towards your Credit Card ending\s*\*?\s*(\d{4})\*?(?:\s+on\s*\*?\s*(\d{2})/(\d{2})/(\d{4}))?""",
    )

    private fun parseCardBillPayment(email: EmailMessage, text: String): ParsedTransaction? {
        val m = cardPaymentRe.find(text) ?: return null
        val amount = AmountParser.toMinor(m.groupValues[1]) ?: return null
        val (d, mo, y) = Triple(m.groupValues[3], m.groupValues[4], m.groupValues[5])
        val date = if (y.isNotEmpty()) runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull() else null
        return tx(email, amount, "Credit card ${m.groupValues[2]} bill", Categorizer.CARD_PAYMENT, "Emirates NBD card payment")
            .copy(date = date ?: email.date, kind = TxKind.TRANSFER)
    }

    private val machineRe = Regex("""(?i)Machine location:\s*\*?([^\n*]+)""")

    private fun parseAtm(email: EmailMessage, text: String): ParsedTransaction? {
        val amount = firstAed(text, Regex("(?i)Amount:")) ?: firstAed(text) ?: return null
        val place = machineRe.find(text)?.groupValues?.get(1)?.trim()
        val merchant = if (place.isNullOrEmpty()) "ATM withdrawal" else "ATM - ${MerchantNormalizer.clean(place)}"
        return tx(email, amount, merchant, "Cash withdrawal", "Emirates NBD ATM")
    }

    private fun parseOnline(email: EmailMessage, text: String, lower: String): ParsedTransaction? {
        val subject = email.subject.lowercase()
        if (subject.contains("local bank transfer") || subject.contains("directremit") || subject.contains("credit card payment")) return null
        val amount = firstAed(text, Regex("(?i)(Debit )?Amount:")) ?: return null
        val merchant = email.subject.replace(Regex("(?i)\\s*payment\\s*$"), "").trim().ifEmpty { "Online payment" }
        val category = if (subject.startsWith("du ") || subject == "du payment") "Mobile & internet" else null
        return tx(email, amount, if (merchant.equals("du", true)) "du" else merchant, category, "Emirates NBD online banking")
    }

    private fun tx(email: EmailMessage, minor: Long, merchant: String, category: String?, source: String) =
        ParsedTransaction(
            date = email.date,
            amount = Money(minor, "AED"),
            merchant = merchant,
            category = category,
            source = Source.GMAIL,
            sourceName = source,
            externalId = email.id,
            description = email.subject.take(200),
        )
}

/** Dream Dubai "Order Confirmation" receipts. */
class DreamDubaiParser : EmailTransactionParser {
    private val totalRe = Regex("""(?i)(?:grandTotal:\s*|Total\s*)AED\s?\(?([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")
    private val dateRe = Regex("""(?i)Purchase Date:\s*\*?(\d{1,2} [A-Za-z]+ \d{4})""")
    private val fmt = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

    override fun matches(email: EmailMessage) = email.from.lowercase().contains("dreamdubai.com")

    override fun parse(email: EmailMessage): ParsedTransaction? {
        if (!email.subject.contains("order", ignoreCase = true)) return null
        val amount = totalRe.findAll(email.body).lastOrNull()?.groupValues?.get(1)?.let(AmountParser::toMinor) ?: return null
        val date = dateRe.find(email.body)?.groupValues?.get(1)?.let {
            runCatching { LocalDate.parse(it, fmt) }.getOrNull()
        } ?: email.date
        return ParsedTransaction(
            date = date,
            amount = Money(amount, "AED"),
            merchant = "Dream Dubai",
            category = "Raffles & draws",
            source = Source.GMAIL,
            sourceName = "Dream Dubai receipt",
            externalId = email.id,
            description = email.subject.take(200),
        )
    }
}
