package app.wealthwise.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UaeParsersTest {
    private val day = LocalDate.of(2026, 11, 2)
    private fun email(from: String, subject: String, body: String) = EmailMessage("id1", from, subject, body, day)

    @Test fun enbdRemittance() {
        val t = EmailParsers.parse(email("Emirates NBD <alert@emiratesnbd.com>", "Emirates NBD Transaction advice for account ending with 2801",
            "AED 1717.40 has been deducted from your account 2801 for issuance of DirectRemit ref E6F57F9238D8."))!!
        assertEquals(171740L, t.amount.minor)
        assertEquals(Categorizer.REMITTANCE, t.category)
    }

    @Test fun enbdSalaryIsIncome() {
        val t = EmailParsers.parse(email("alert@emiratesnbd.com", "Emirates NBD Transaction advice",
            "Salary of AED 3,650.00 has been credited to your account 2801."))!!
        assertEquals(-365000L, t.amount.minor)
        assertEquals(Categorizer.INCOME, t.category)
    }

    @Test fun enbdCardBillPaymentSkipped() {
        assertNull(EmailParsers.parse(email("alert@emiratesnbd.com", "Emirates NBD Transaction advice",
            "AED 843.62 has been deducted from your account towards payment of your Credit Card ending 2753.")))
        assertNull(EmailParsers.parse(email("CardPayment@emiratesnbd.com", "Thank you for your Credit Card bill payment",
            "Payment of AED 843.62 towards your Credit Card ending 2753 on 02/11/2026")))
    }

    @Test fun enbdDuplicateTransferSkipped() {
        assertNull(EmailParsers.parse(email("OnlineBanking@emiratesnbd.com", "Local Bank Transfer", "Amount: AED 400.00")))
    }

    @Test fun enbdAtm() {
        val t = EmailParsers.parse(email("ATMBanking@emiratesnbd.com", "Cash Withdrawal",
            "Your transaction completed on *13th Nov 2026*\nAmount: AED 100.00\nMachine location: NASSEM AL MADINA SUPERMARKET\n"))!!
        assertEquals(10000L, t.amount.minor)
        assertEquals("ATM - Nassem Al Madina Supermarket", t.merchant)
        assertEquals("Cash withdrawal", t.category)
    }

    @Test fun enbdDuPayment() {
        val t = EmailParsers.parse(email("OnlineBanking@emiratesnbd.com", "DU payment",
            "Payment for 0525883955\nDebit Amount: AED 20.00\nPaid from credit card 2753"))!!
        assertEquals(2000L, t.amount.minor)
        assertEquals("du", t.merchant)
        assertEquals("Mobile & internet", t.category)
    }

    @Test fun dreamDubaiReceipt() {
        val t = EmailParsers.parse(email("Dream Dubai <support@dreamdubai.com>", "Order Confirmation",
            "Order 26990765\nPurchase Date: *30 November 2026, 9:12 PM*\nSubtotal AED92.00\nTotal AED92.00"))!!
        assertEquals(9200L, t.amount.minor)
        assertEquals(LocalDate.of(2026, 11, 30), t.date)
        assertEquals("Raffles & draws", t.category)
    }

    @Test fun realCsvMatchesSummaryTotals() {
        val text = javaClass.getResource("/sample-transactions.csv")!!.readText()
        val r = CsvImporter.parse(text)
        assertEquals(19, r.transactions.size)
        assertEquals(emptyList(), r.errors)
        val items = r.transactions.map { SpendItem(YearMonth.from(it.date), it.category ?: "Other", it.merchant, it.amount.minor) }
        assertEquals(316908L, Summaries.month(items, YearMonth.of(2026, 10)).totalMinor)
        assertEquals(247990L, Summaries.month(items, YearMonth.of(2026, 11)).totalMinor)
        assertEquals(365000L, Summaries.month(items, YearMonth.of(2026, 11)).incomeMinor)
    }
}
