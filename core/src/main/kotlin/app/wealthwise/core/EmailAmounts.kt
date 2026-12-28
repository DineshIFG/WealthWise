package app.wealthwise.core

/**
 * Finds the first amount with a currency in an email, for banks in any country:
 * "LKR 2,450.00", "$12.99", "Rs. 500", "1.234,50 €", "50.000 VND".
 */
object EmailAmounts {
    private const val NUMBER =
        """(?:[0-9]{1,3}(?:,[0-9]{2,3})+(?:\.[0-9]{1,3})?|[0-9]{1,3}(?:\.[0-9]{3})+(?:,[0-9]{1,2})?|""" +
            """[0-9]{1,3}(?:[ \u00A0\u202F][0-9]{3})+[.,][0-9]{2}|[0-9]+(?:[.,][0-9]{1,3})?)(?![0-9])"""

    /** Codes that are also English words ("ALL 5 items", "TOP 10"): only read as money when it is the app currency. */
    private val wordCodes = setOf("ALL", "TOP", "TRY", "CUP", "MOP", "BAM", "GEL", "SOS", "PEN", "MAD")

    /** Codes accepted in any letter case. The rest must be in capitals. */
    private const val ANY_CASE = "(?i:AED|LKR|USD|EUR|GBP|INR)"

    private const val SIGNS =
        """US\$|AU\$|CA\$|NZ\$|HK\$|A\$|C\$|S\$|R\$|\$|€|£|₹|¥|₩|₱|฿|₫|₦|₺|₨|(?i:Rs)|RM|Rp|KSh"""

    private val fixedSigns = mapOf(
        "US$" to "USD", "A$" to "AUD", "AU$" to "AUD", "C$" to "CAD", "CA$" to "CAD", "NZ$" to "NZD", "HK$" to "HKD",
        "S$" to "SGD", "R$" to "BRL", "€" to "EUR", "£" to "GBP", "₹" to "INR", "₩" to "KRW", "₱" to "PHP",
        "฿" to "THB", "₫" to "VND", "₦" to "NGN", "₺" to "TRY", "RM" to "MYR", "RP" to "IDR", "KSH" to "KES",
    )

    /** Countries that write their own currency as a plain "$" or "Rs". */
    private val dollarSign = setOf(
        "USD", "AUD", "CAD", "NZD", "SGD", "HKD", "TWD", "MXN", "ARS", "CLP", "COP", "UYU", "BBD", "BSD", "BZD", "BMD",
        "BND", "FJD", "GYD", "JMD", "KYD", "LRD", "NAD", "SBD", "SRD", "TTD", "XCD",
    )
    private val rupeeSign = setOf("LKR", "INR", "PKR", "NPR", "MUR", "SCR")

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun regexFor(appCurrency: String): Regex = cache.getOrPut(appCurrency) {
        val codes = Currencies.all.map { it.code }.filter { it !in wordCodes || it == appCurrency }.joinToString("|")
        val unit = "$ANY_CASE|$codes|$SIGNS"
        Regex("""(?<![A-Za-z])($unit)\.?\s?($NUMBER)|(?<![0-9.,])($NUMBER)\s?($unit)(?![A-Za-z$])""")
    }

    /** Minor units and currency code of the first amount in [text], or null. */
    fun first(text: String, appCurrency: String): Pair<Long, String>? {
        val m = regexFor(appCurrency).find(text) ?: return null
        val unit = m.groupValues[1].ifEmpty { m.groupValues[4] }
        val number = m.groupValues[2].ifEmpty { m.groupValues[3] }
        val currency = currencyOf(unit, appCurrency)
        val minor = AmountParser.toMinor(number, dotThousands = !Currencies.usesThreeDecimals(currency)) ?: return null
        return minor to currency
    }

    private fun currencyOf(unit: String, appCurrency: String): String {
        val u = unit.uppercase()
        return when (u) {
            "$" -> if (appCurrency in dollarSign) appCurrency else "USD"
            "RS", "₨" -> if (appCurrency in rupeeSign) appCurrency else "LKR"
            "¥" -> if (appCurrency == "CNY") "CNY" else "JPY"
            else -> fixedSigns[u] ?: u
        }
    }
}
