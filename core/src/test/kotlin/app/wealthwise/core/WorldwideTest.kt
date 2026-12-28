package app.wealthwise.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldwideAmountsTest {
    @Test fun decimalCommaAndThousands() {
        assertEquals(1250L, AmountParser.toMinor("12,50"))
        assertEquals(123450L, AmountParser.toMinor("1.234,50"))
        assertEquals(150000L, AmountParser.toMinor("1,500"))
        assertEquals(123456700L, AmountParser.toMinor("1,234,567"))
        assertEquals(12345678L, AmountParser.toMinor("1,23,456.78"))
        assertEquals(1250L, AmountParser.toMinor("12.500"))
        assertEquals(5000000L, AmountParser.toMinor("50.000", dotThousands = true))
        assertNull(AmountParser.toMinor("."))
        assertNull(AmountParser.toMinor("99999999999999999999"))
    }

    @Test fun inputRoundTrips() {
        for (v in listOf(150050L, 150000L, 5L, -1205L)) assertEquals(v, AmountParser.toMinor(AmountParser.toInput(v)))
    }

    private fun first(text: String, app: String = "USD") = EmailAmounts.first(text, app)

    @Test fun codesAndSigns() {
        assertEquals(245000L to "LKR", first("used for LKR 2,450.00 at KEELLS"))
        assertEquals(1299L to "USD", first("You paid \$12.99 to Netflix"))
        assertEquals(1299L to "AUD", first("You paid \$12.99 to Netflix", "AUD"))
        assertEquals(1299L to "USD", first("You paid US\$12.99 to Netflix", "AUD"))
        assertEquals(50000L to "INR", first("Rs.500 debited", "INR"))
        assertEquals(50000L to "PKR", first("Rs 500.00 debited", "PKR"))
        assertEquals(50000L to "LKR", first("Rs. 500.00 debited", "AED"))
        assertEquals(450L to "GBP", first("£4.50 at Tesco"))
        assertEquals(123450L to "EUR", first("Zahlung 1.234,50 € an Lidl"))
        assertEquals(123450L to "EUR", first("Paiement de 1 234,50 EUR"))
        assertEquals(5000000L to "IDR", first("Rp 50.000 di Grab", "IDR"))
        assertEquals(5000000L to "VND", first("50.000 VND"))
        assertEquals(1250L to "KWD", first("KWD 12.500 spent", "KWD"))
        assertEquals(10000L to "NGN", first("₦100.00 debit"))
    }

    @Test fun ordinaryWordsAreNotMoney() {
        assertNull(first("TOP 10 offers, ALL 5 items"))
        assertNull(first("Order 12345 shipped"))
        assertEquals(20000L to "TRY", first("TRY 200.00 harcama", "TRY"))
    }

    @Test fun genericParserUsesAppCurrency() {
        val e = EmailMessage("x", "HDFC <alerts@hdfcbank.net>", "Transaction alert", "Rs.1,250.00 was debited at BIGBASKET on 04-12-26", LocalDate.of(2026, 12, 4))
        val t = EmailParsers.parse(e, "INR")!!
        assertEquals(Money(125000, "INR"), t.amount)
    }
}

class WorldwideCurrenciesTest {
    @Test fun coversCountries() {
        val want = mapOf("LK" to "LKR", "AE" to "AED", "IN" to "INR", "US" to "USD", "DE" to "EUR", "GB" to "GBP", "NG" to "NGN", "BR" to "BRL", "id" to "IDR", "KE" to "KES")
        want.forEach { (c, code) -> assertEquals(code, Currencies.forCountry(c)) }
        assertNull(Currencies.forCountry(""))
        assertNull(Currencies.forCountry("ZZ"))
        assertNull(Currencies.forCountry(null))
        assertEquals(Currencies.all.size, Currencies.all.map { it.code }.toSet().size)
        assertTrue(Currencies.all.size > 140)
    }

    @Test fun search() {
        assertTrue("LKR" in Currencies.search("sri").map { it.code })
        assertEquals(listOf("LKR"), Currencies.search("lkr").map { it.code })
    }
}

class WorldwideCategoriesTest {
    private val c = Categorizer()

    @Test fun wordsMatchWholeWords() {
        assertEquals("Other", c.categorize("Beauty Treatment Centre"))
        assertEquals("Travel", c.categorize("SriLankan Airlines"))
        assertEquals("Transfers", c.categorize("Transfer International"))
        assertEquals("Income", c.categorize("Transfer in"))
        assertEquals("Cash withdrawal", c.categorize("ATM Main Street"))
        assertEquals("Groceries", c.categorize("TESCO STORES 1234"))
        assertEquals("Other", c.categorize("Currently Unknown"))
    }

    @Test fun oldBackupCategoryIsRenamed() {
        val r = CsvImporter.parse("date,amount,merchant,category\n2026-12-01,10,X,Remittance to Sri Lanka\n")
        assertEquals("Remittance", r.transactions.single().category)
        assertTrue(Categorizer.DEFAULT_CATEGORIES.none { "Sri Lanka" in it })
    }
}
