package app.wealthwise.core

import java.math.BigDecimal
import java.math.RoundingMode

object AmountParser {
    private val cleanup = Regex("""[^0-9.\-]""")

    /** Parses "1,234.50", "LKR 1,234.50", "(12.00)", "-12" into minor units, or null. */
    fun toMinor(raw: String): Long? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        var negative = false
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true
            s = s.substring(1, s.length - 1)
        }
        s = s.replace(cleanup, "")
        if (s.startsWith("-")) {
            negative = !negative
            s = s.substring(1)
        }
        if (s.isEmpty() || s.count { it == '.' } > 1 || s.contains('-')) return null
        val value = try {
            BigDecimal(s).setScale(2, RoundingMode.HALF_UP)
        } catch (e: NumberFormatException) {
            return null
        }
        val minor = value.movePointRight(2).longValueExact()
        return if (negative) -minor else minor
    }
}
