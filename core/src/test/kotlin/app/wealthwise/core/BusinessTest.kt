package app.wealthwise.core

import java.sql.DriverManager
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BusinessTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun tx(
        day: String, minor: Long, purpose: Purpose = Purpose.BUSINESS, kind: TxKind = TxKind.SPEND,
        wallet: Wallet = Wallet.CASH, category: String = "Stock & supplies", currency: String = "LKR",
    ) = d(day).let { DatedItem(it, SpendItem(YearMonth.from(it), category, "X", minor, currency, kind, wallet, purpose)) }

    private val dec = YearMonth.of(2026, 12)
    private val day = listOf(
        tx("2026-12-10", 100_00, kind = TxKind.CASH_IN), // float
        tx("2026-12-10", -500_00, category = "Sales"),
        tx("2026-12-10", -200_00, category = "Sales", wallet = Wallet.BANK),
        tx("2026-12-10", 300_00),
        tx("2026-12-10", 150_00, kind = TxKind.DRAWING),
        tx("2026-12-10", 40_00, purpose = Purpose.PERSONAL, category = "Dining"),
    )

    @Test fun cashIsKeptApart() {
        val items = day.map { it.item }
        assertEquals(150_00, CashWallet.balance(items, "LKR", Purpose.BUSINESS)) // 100 + 500 - 300 - 150
        assertEquals(110_00, CashWallet.balance(items, "LKR")) // 150 taken home - 40
        assertTrue(CashWallet.hasActivity(listOf(day[4].item)))
        // Only business cash: nothing to show in the household wallet.
        assertEquals(false, CashWallet.hasActivity(listOf(day[1].item)))
    }

    @Test fun householdSeesProfitAsIncome() {
        val s = Summaries.month(day.map { it.item }, dec, "LKR")
        assertEquals(40_00, s.totalMinor)
        assertEquals(400_00, s.incomeMinor)
        assertEquals(listOf("Dining" to 40_00L), s.byCategory)
        assertEquals(0, s.cashInMinor)
        val b = Summaries.budgets(day.map { it.item }, dec, mapOf("Stock & supplies" to 1L), "LKR").single()
        assertEquals(0, b.spent.minor)
        assertEquals(40_00, WeeklyRecap.build(day, d("2026-12-07"), "LKR")!!.totalMinor)
    }

    @Test fun report() {
        val r = BusinessReport.week(day + tx("2026-12-03", -100_00) + tx("2026-12-12", 50_00, category = "Wages") + tx("2026-12-12", -9, currency = "USD"),
            d("2026-12-07"), "LKR")
        assertEquals(700_00, r.incomeMinor); assertEquals(350_00, r.costMinor); assertEquals(350_00, r.profitMinor)
        assertEquals(150_00, r.drawnMinor); assertEquals(100_00, r.previousProfitMinor)
        assertEquals(7, r.byDay.size); assertEquals(d("2026-12-10") to 400_00L, r.bestDay)
        assertEquals(listOf("Stock & supplies" to 300_00L, "Wages" to 50_00L), r.costsByCategory)
        val empty = BusinessReport.month(emptyList(), dec, "LKR")
        assertTrue(empty.isEmpty); assertNull(empty.bestDay); assertNull(empty.previousProfitMinor); assertEquals(31, empty.byDay.size)
    }

    @Test fun averageDay() {
        val items = listOf(tx("2026-12-01", -1000_00), tx("2026-12-05", 300_00), tx("2026-12-11", -999_00),
            tx("2026-12-03", 50_00, purpose = Purpose.PERSONAL))
        assertNull(AverageDay.of(items, d("2026-12-07"), "LKR"))
        assertEquals(AverageDay(70_00, 10), AverageDay.of(items, d("2026-12-11"), "LKR"))
        assertEquals(30, AverageDay.of(items, d("2027-01-05"), "LKR")!!.days)
        assertEquals(0, AverageDay.of(listOf(tx("2026-12-01", 5_00)), d("2026-12-20"), "LKR")!!.perDayMinor)
    }

    @Test fun leftToSpendFromTheAverage() {
        val s = Summaries.month(listOf(tx("2026-12-10", -1000_00).item), dec, "LKR")
        val l = LeftToSpend.compute(d("2026-12-22"), s, 99_999_00, emptyList(), emptyList(), AverageDay(50_00, 30))!!
        assertEquals(1450_00, l.incomeMinor) // 1000 + 9 more days at 50
        assertEquals(145_00, l.perDayMinor)
    }

    @Test fun setAside() {
        fun bill(f: BillFrequency) = BillPlan(300_00, d("2026-12-31"), f).perDayMinor
        assertEquals(10_00, bill(BillFrequency.MONTHLY)); assertEquals(4286, bill(BillFrequency.WEEKLY)); assertEquals(83, bill(BillFrequency.YEARLY))
    }

    @Test fun creditBook() {
        assertEquals(500, CreditAction.GAVE.signed(500)); assertEquals(-500, CreditAction.THEY_PAID.signed(500))
        assertEquals(-500, CreditAction.TOOK.signed(500)); assertEquals(500, CreditAction.I_PAID.signed(500))
        assertEquals(CreditAction.THEY_PAID, CreditAction.suggested(1)); assertEquals(CreditAction.I_PAID, CreditAction.suggested(-1))
        fun e(a: CreditAction, loan: Boolean, w: Wallet?) = CreditMoney.effect(a, 500, loan, w)
        assertNull(e(CreditAction.GAVE, false, Wallet.CASH)) // goods on credit: no money yet
        assertEquals(CreditMoney.Effect(TxKind.SPEND, -500), e(CreditAction.THEY_PAID, false, Wallet.BANK))
        assertEquals(CreditMoney.Effect(TxKind.SPEND, 500), e(CreditAction.I_PAID, false, Wallet.CASH))
        assertEquals(CreditMoney.Effect(TxKind.CASH_IN, -500), e(CreditAction.GAVE, true, Wallet.CASH)) // lent cash
        assertEquals(CreditMoney.Effect(TxKind.CASH_IN, 500), e(CreditAction.THEY_PAID, true, Wallet.CASH))
        assertNull(e(CreditAction.THEY_PAID, true, Wallet.BANK))
        assertNull(e(CreditAction.THEY_PAID, false, null))
    }

    @Test fun purposeInBackups() {
        val t = ParsedTransaction(d("2026-12-01"), Money(-5000, "LKR"), "Sales", "Sales", Source.MANUAL, kind = TxKind.SPEND, purpose = Purpose.BUSINESS)
        assertEquals(Purpose.BUSINESS, CsvImporter.parse(CsvExporter.write(listOf(t))).transactions.single().purpose)
        assertNull(CsvImporter.parse("date,amount\n2026-12-01,10\n").transactions.single().purpose)
    }

    @Test fun migration() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            c.createStatement().use { st ->
                st.execute("CREATE TABLE transactions (id INTEGER PRIMARY KEY, category TEXT NOT NULL)")
                st.execute("CREATE TABLE bills (id INTEGER PRIMARY KEY, name TEXT NOT NULL)")
                st.execute("CREATE TABLE merchant_rules (merchantKey TEXT PRIMARY KEY, category TEXT NOT NULL)")
                st.execute("INSERT INTO transactions VALUES (1, 'Dining')")
                DbMigrations.V3_TO_V4.forEach { st.execute(it) }
                st.executeQuery("SELECT purpose FROM transactions").use { it.next(); assertEquals("PERSONAL", it.getString(1)) }
                st.execute("INSERT INTO day_closes VALUES (1, 'LKR', 10, 9, NULL)")
                st.execute("INSERT INTO credit_people (name, currency, createdAt) VALUES ('N', 'LKR', 0)")
                st.execute("INSERT INTO credit_entries (personId, epochDay, amountMinor, loan) VALUES (1, 1, 1, 0)")
            }
        }
    }
}
