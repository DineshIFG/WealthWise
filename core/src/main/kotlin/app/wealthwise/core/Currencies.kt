package app.wealthwise.core

/** Currencies the user can pick in Settings. Amounts are stored with 2 decimals for all of them. */
object Currencies {
    data class Info(val code: String, val name: String, val decimals: Int = 2)

    val all: List<Info> = listOf(
        Info("AED", "UAE dirham"),
        Info("LKR", "Sri Lankan rupee"),
        Info("USD", "US dollar"),
        Info("EUR", "Euro"),
        Info("GBP", "British pound"),
        Info("INR", "Indian rupee"),
        Info("SAR", "Saudi riyal"),
        Info("QAR", "Qatari riyal"),
        Info("OMR", "Omani rial"),
        Info("KWD", "Kuwaiti dinar"),
        Info("BHD", "Bahraini dinar"),
        Info("PKR", "Pakistani rupee"),
        Info("BDT", "Bangladeshi taka"),
        Info("NPR", "Nepalese rupee"),
        Info("MVR", "Maldivian rufiyaa"),
        Info("PHP", "Philippine peso"),
        Info("SGD", "Singapore dollar"),
        Info("MYR", "Malaysian ringgit"),
        Info("THB", "Thai baht"),
        Info("CNY", "Chinese yuan"),
        Info("JPY", "Japanese yen", 0),
        Info("KRW", "South Korean won", 0),
        Info("AUD", "Australian dollar"),
        Info("NZD", "New Zealand dollar"),
        Info("CAD", "Canadian dollar"),
        Info("CHF", "Swiss franc"),
        Info("ZAR", "South African rand"),
        Info("EGP", "Egyptian pound"),
    )

    private val byCode = all.associateBy { it.code }

    fun info(code: String): Info? = byCode[code.uppercase()]

    /** Decimals to show: 0 for currencies like JPY, otherwise 2. Unknown codes use 2. */
    fun decimals(code: String): Int = info(code)?.decimals ?: 2

    /** A 3-letter ISO code, or null. */
    fun normalize(raw: String): String? = raw.trim().uppercase().takeIf { it.length == 3 && it.all { c -> c in 'A'..'Z' } }
}
