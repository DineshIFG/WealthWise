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

    @Test fun enbdCardBillPaymentIsListedButNotSpending() {
        // Anonymised sample of the CardPayment@ receipt (HTML converted to text, with * bold markers).
        val t = EmailParsers.parse(email("Emirates NBD <CardPayment@emiratesnbd.com>", "Thank you for your Credit Card bill payment",
            "Your Credit Card payment\n| *Dear CUSTOMER,* Payment of *AED 1,250.50* towards your Credit Card ending *1234* on *05/12/2026* was received through Online Banking. |\n| *Your available limit is* | *AED 9,999.00* |"))!!
        assertEquals(125050L, t.amount.minor)
        assertEquals(Categorizer.CARD_PAYMENT, t.category)
        assertEquals(LocalDate.of(2026, 12, 5), t.date)
        assertEquals("Credit card 1234 bill", t.merchant)
        assertEquals(false, Categorizer.countsAsSpending(t.category!!))
    }

    @Test fun enbdCardBillPaymentDuplicatesSkipped() {
        // The same payment also comes as an alert@ debit and an OnlineBanking@ confirmation: only CardPayment@ is kept.
        assertNull(EmailParsers.parse(email("alert@emiratesnbd.com", "Emirates NBD Transaction advice for account ending with 0000",
            "AED 1,250.50 has been deducted from your account 101XXX00XXX01 towards payment of your Credit Card ending 1234.")))
        assertNull(EmailParsers.parse(email("OnlineBanking@emiratesnbd.com", "Credit card payment",
            "Please see details of your credit card payment below. *Payment from: *Current account ending with 0000 * Credit card: * 400000******1234 * Amount: * AED 1,250.50 * Status: * Success")))
    }

    @Test fun cardBillPaymentNotDoubleCounted() {
        val nov = YearMonth.of(2026, 11)
        val items = listOf(
            SpendItem(nov, "Mobile & internet", "du", 2000),
            SpendItem(nov, "Raffles & draws", "Dream Dubai", 9200),
            SpendItem(nov, Categorizer.CARD_PAYMENT, "Credit card 1234 bill", 11200),
        )
        val s = Summaries.month(items, nov)
        assertEquals(11200L, s.totalMinor)
        assertEquals(listOf("Raffles & draws", "Mobile & internet"), s.byCategory.map { it.first })
        assertEquals(false, s.topMerchants.any { it.first == "Credit card 1234 bill" })
        assertEquals(0L, s.incomeMinor)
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
