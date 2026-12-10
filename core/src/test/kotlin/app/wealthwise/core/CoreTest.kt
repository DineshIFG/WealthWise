package app.wealthwise.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmountParserTest {
    @Test fun parsesCommonFormats() {
        assertEquals(123450L, AmountParser.toMinor("1,234.50"))
        assertEquals(245000L, AmountParser.toMinor("LKR 2,450.00"))
        assertEquals(-1200L, AmountParser.toMinor("(12.00)"))
        assertEquals(-1200L, AmountParser.toMinor("-12"))
        assertNull(AmountParser.toMinor("abc"))
        assertNull(AmountParser.toMinor("1.2.3"))
    }
}

class CsvImporterTest {
    @Test fun importsExpectedHeader() {
        val csv = """
            date,amount,currency,merchant,category,source,message_id,description
            2026-12-01,"2,450.00",LKR,KEELLS SUPER,,HNB,abc123,"Card used at Keells, Colombo"
            2026-12-02,-500,LKR,Daraz,Shopping,Sampath,def456,Refund
            bad-date,10,LKR,X,,,,
        """.trimIndent()
        val r = CsvImporter.parse(csv)
        assertEquals(2, r.transactions.size)
        assertEquals(1, r.errors.size)
        val t = r.transactions[0]
        assertEquals(LocalDate.of(2026, 12, 1), t.date)
        assertEquals(245000L, t.amount.minor)
        assertEquals("abc123", t.externalId)
        assertEquals("Card used at Keells, Colombo", t.description)
        assertEquals(-50000L, r.transactions[1].amount.minor)
    }

    @Test fun acceptsAliasesAndOtherDateFormats() {
        val csv = "Transaction Date,Amt,Payee\n05/12/2026,99.99,Netflix\n"
        val r = CsvImporter.parse(csv)
        assertEquals(LocalDate.of(2026, 12, 5), r.transactions.single().date)
        assertEquals("Netflix", r.transactions.single().merchant)
        assertEquals("AED", r.transactions.single().amount.currency)
    }

    @Test fun rejectsMissingColumns() {
        assertTrue(CsvImporter.parse("merchant\nX\n").errors.isNotEmpty())
    }
}

class EmailParserTest {
    private fun email(subject: String, body: String) =
        EmailMessage("m1", "HNB Alerts <alerts@hnb.lk>", subject, body, LocalDate.of(2026, 12, 4))

    @Test fun parsesCardAlert() {
        val t = EmailParsers.parse(email("Transaction Alert", "Your card ending 1234 was used for LKR 2,450.00 at KEELLS SUPER on 04/12/2026."))!!
        assertEquals(245000L, t.amount.minor)
        assertEquals("Keells Super", t.merchant)
        assertEquals("m1", t.externalId)
    }

    @Test fun parsesRefundAsNegative() {
        val t = EmailParsers.parse(email("Refund processed", "Rs. 1,000.00 has been refunded to your account from DARAZ."))!!
        assertEquals(-100000L, t.amount.minor)
    }

    @Test fun ignoresOtp() {
        assertNull(EmailParsers.parse(email("Your OTP", "Use OTP 123456 for your purchase of LKR 500.00")))
    }

    @Test fun ignoresNonTransactions() {
        assertNull(EmailParsers.parse(email("Hello", "Meeting at 5pm")))
    }
}

class CategorizerTest {
    @Test fun keywordsAndUserRulesWork() {
        assertEquals("Groceries", Categorizer().categorize("Keells Super"))
        assertEquals("Subscriptions", Categorizer().categorize("NETFLIX.COM"))
        assertEquals("Other", Categorizer().categorize("Some Shop"))
        val rules = mapOf(MerchantNormalizer.key("Some Shop") to "Shopping")
        assertEquals("Shopping", Categorizer(rules).categorize("SOME SHOP"))
    }
}

class SummariesTest {
    private val dec = YearMonth.of(2026, 12)
    private val items = listOf(
        SpendItem(dec, "Groceries", "Keells", 50000),
        SpendItem(dec, "Groceries", "Cargills", 30000),
        SpendItem(dec, "Dining", "KFC", 20000),
        SpendItem(YearMonth.of(2026, 11), "Dining", "KFC", 99999),
    )

    @Test fun monthSummary() {
        val s = Summaries.month(items, dec)
        assertEquals(100000L, s.totalMinor)
        assertEquals("Groceries" to 80000L, s.byCategory.first())
        assertEquals("Keells", s.topMerchants.first().first)
    }

    @Test fun budgetLevels() {
        val b = Summaries.budgets(items, dec, mapOf("Groceries" to 90000L, "Dining" to 10000L), "AED")
        assertEquals(BudgetStatus.Level.OVER, b.first { it.category == "Dining" }.level)
        assertEquals(BudgetStatus.Level.WARNING, b.first { it.category == "Groceries" }.level)
    }
}
