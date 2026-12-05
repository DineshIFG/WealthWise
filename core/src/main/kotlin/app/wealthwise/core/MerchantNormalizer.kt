package app.wealthwise.core

object MerchantNormalizer {
    private val noise = Regex("""(?i)\b(pvt|ltd|plc|private|limited|inc|llc)\b\.?""")
    private val spaces = Regex("""\s+""")

    /** "KEELLS SUPER - COLOMBO 03 PVT LTD" -> "Keells Super - Colombo 03" */
    fun clean(raw: String): String {
        val s = raw.replace(noise, " ").replace('*', ' ').replace(spaces, " ").trim().trim('-', ',', '.').trim()
        if (s.isEmpty()) return raw.trim()
        return s.split(' ').joinToString(" ") { w ->
            if (w.any { it.isDigit() }) w else w.lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    /** Key used for merchant -> category rules. */
    fun key(merchant: String): String = merchant.lowercase().replace(Regex("""[^a-z]"""), "")
}
