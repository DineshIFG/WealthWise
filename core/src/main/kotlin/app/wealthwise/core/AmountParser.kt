package app.wealthwise.core

import java.math.BigDecimal
import java.math.RoundingMode

object AmountParser {
    private val cleanup = Regex("""[^0-9.,\-]""")

    /**
     * Parses "1,234.50", "LKR 1,234.50", "1.234,50", "12,50", "(12.00)", "-12" into minor units, or null.
     *
     * When both separators appear, the last one is the decimal point. A single comma followed by one or
     * two digits is a decimal comma (most of Europe, Latin America). A dot is a decimal point, unless
     * [dotThousands] is on and it is followed by exactly three digits ("IDR 50.000").
     */
    fun toMinor(raw: String, dotThousands: Boolean = false): Long? {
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
        s = withDecimalPoint(s, dotThousands) ?: return null
        if (s.none { it in '0'..'9' } || s.contains('-')) return null
        val value = try {
            BigDecimal(s).setScale(2, RoundingMode.HALF_UP)
        } catch (e: NumberFormatException) {
            return null
        }
        val minor = try {
            value.movePointRight(2).longValueExact()
        } catch (e: ArithmeticException) {
            return null
        }
        return if (negative) -minor else minor
    }

    /** Minor units as the user would type them: 150050 -> "1500.50", 150000 -> "1500". */
    fun toInput(minor: Long): String {
        val abs = kotlin.math.abs(minor)
        val body = if (abs % 100 == 0L) "${abs / 100}" else "${abs / 100}.${"%02d".format(java.util.Locale.ROOT, abs % 100)}"
        return if (minor < 0) "-$body" else body
    }

    /** Removes thousands separators and makes the decimal separator a dot. Null when it is not a number. */
    private fun withDecimalPoint(s: String, dotThousands: Boolean): String? {
        val commas = s.count { it == ',' }
        val dots = s.count { it == '.' }
        val out = when {
            commas > 0 && dots > 0 ->
                if (s.lastIndexOf(',') > s.lastIndexOf('.')) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            commas == 1 && s.length - s.indexOf(',') - 1 in 1..2 -> s.replace(',', '.')
            commas > 0 -> s.replace(",", "")
            dots > 0 && dotThousands && s.split('.').drop(1).all { it.length == 3 } -> s.replace(".", "")
            else -> s
        }
        return out.takeIf { it.count { c -> c == '.' } <= 1 }
    }
}
