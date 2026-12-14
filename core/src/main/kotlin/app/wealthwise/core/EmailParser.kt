package app.wealthwise.core

import java.time.LocalDate

/** A Gmail message reduced to what the parsers need. */
data class EmailMessage(
    val id: String,
    val from: String,
    val subject: String,
    val body: String,
    val date: LocalDate,
    /** RFC 822 Message-ID header; the same email delivered to two inboxes has the same one. */
    val rfcMessageId: String? = null,
)

/** One parser per bank or receipt sender. Return null when the email is not a transaction. */
interface EmailTransactionParser {
    fun matches(email: EmailMessage): Boolean
    fun parse(email: EmailMessage): ParsedTransaction?
}

/**
 * Generic parser for card / bank alerts and receipts, e.g.
 * "Your card ending 1234 was used for LKR 2,450.00 at KEELLS SUPER on 04/12/2026".
 * Bank-specific parsers can be added in front of it in [EmailParsers.all].
 */
class GenericAlertParser : EmailTransactionParser {
    private val amountRe = Regex(
        """(?i)\b(AED|LKR|Rs\.?|USD|US\$|\$|EUR|GBP|INR)\s?([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
    )
    private val merchantRe = Regex(
        """(?i)\b(?:at|to|@|merchant[:\s]+|from merchant)\s+([A-Z0-9][A-Za-z0-9&'.\- ]{1,40}?)(?=\s+(?:on|for|using|via|with|at)\b|[.,;\n]|$)""",
    )
    private val spendWords = Regex("""(?i)\b(debited|debit|spent|purchase|paid|payment|used|charged|withdrawn|withdrawal|transaction|receipt|order)\b""")
    private val creditWords = Regex("""(?i)\b(credited|refund|refunded|reversal|reversed|deposit(ed)?)\b""")
    private val atmRe = Regex("""(?i)\bATM\b|cash withdrawal""")
    private val ignoreWords = Regex("""(?i)\b(otp|one[- ]time password|statement is ready|declined|failed|unsuccessful|promo|offer)\b""")

    override fun matches(email: EmailMessage) = true

    override fun parse(email: EmailMessage): ParsedTransaction? {
        val text = "${email.subject}\n${email.body}"
        if (ignoreWords.containsMatchIn(text)) return null
        val isCredit = creditWords.containsMatchIn(text)
        if (!isCredit && !spendWords.containsMatchIn(text)) return null
        val m = amountRe.find(text) ?: return null
        val minor = AmountParser.toMinor(m.groupValues[2]) ?: return null
        if (minor == 0L) return null
        val currency = normalizeCurrency(m.groupValues[1])
        val merchant = merchantRe.find(text)?.groupValues?.get(1)?.trim()?.trimEnd('.')
            ?: senderName(email.from)
        val atm = !isCredit && atmRe.containsMatchIn(text) && text.contains("withdr", ignoreCase = true)
        return ParsedTransaction(
            date = email.date,
            amount = Money(if (isCredit) -minor else minor, currency),
            merchant = if (atm) "ATM withdrawal" else MerchantNormalizer.clean(merchant),
            category = if (atm) CashRules.CASH_WITHDRAWAL else null,
            source = Source.GMAIL,
            sourceName = senderName(email.from),
            externalId = email.id,
            description = email.subject.take(200),
        )
    }

    private fun normalizeCurrency(raw: String): String = when (raw.uppercase().trimEnd('.')) {
        "RS", "LKR" -> "LKR"
        "$", "US$", "USD" -> "USD"
        else -> raw.uppercase()
    }

    private fun senderName(from: String): String =
        from.substringBefore('<').trim().trim('"').ifEmpty { from.substringAfter('@').substringBefore('>') }
}

object EmailParsers {
    /** Order matters: the first parser that matches and returns a result wins. */
    val all: List<EmailTransactionParser> = listOf(EmiratesNbdParser(), DreamDubaiParser(), GenericAlertParser())

    /** The first parser whose [EmailTransactionParser.matches] is true decides; it may return null to skip the email. */
    fun parse(email: EmailMessage): ParsedTransaction? =
        all.firstOrNull { it.matches(email) }?.parse(email)

    /**
     * Bump when parsers learn to read emails they used to skip. The apps then look back 6 months
     * again on the next sync, so older emails are read with the new rules (duplicates are ignored).
     */
    const val PARSER_VERSION = 2

    /** Gmail search query for likely transaction emails. */
    const val GMAIL_QUERY =
        "(from:emiratesnbd.com OR from:dreamdubai.com OR debited OR \"transaction alert\" OR receipt OR \"order confirmation\") -from:statement@emiratesnbd.com -otp -category:promotions"
}
