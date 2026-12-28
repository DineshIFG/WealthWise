package app.wealthwise.core

import java.sql.DriverManager
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun d(s: String): LocalDate = LocalDate.parse(s)

class GoalPlanTest {
    private val dec = YearMonth.of(2026, 12)

    @Test fun progressAndMonthlyNeed() {
        val g = GoalPlan(300_000, d("2027-02-10"), listOf(d("2026-11-05") to 60_000, d("2026-12-02") to 30_000))
        assertEquals(90_000, g.savedMinor)
        assertEquals(0.3, g.fraction, 1e-9)
        assertEquals(80_000, g.neededIn(dec)) // 2400 left before December, over Dec, Jan, Feb
        assertEquals(80_000, g.reservedIn(dec))
        assertEquals(30_000, g.savedIn(dec))
    }

    @Test fun savingMoreThanPlannedReservesIt() {
        assertEquals(50_000, GoalPlan(100_000, null, listOf(d("2026-12-02") to 50_000)).reservedIn(dec))
        assertEquals(0, GoalPlan(100_000, null, listOf(d("2026-12-02") to -5_000)).reservedIn(dec))
    }

    @Test fun pastDateAsksForTheRest() = assertEquals(100_000, GoalPlan(100_000, d("2026-10-01"), emptyList()).neededIn(dec))

    @Test fun reached() {
        val g = GoalPlan(100, d("2027-01-01"), listOf(d("2026-11-01") to 150))
        assertTrue(g.reached); assertEquals(1.0, g.fraction); assertEquals(0, g.neededIn(dec))
    }
}

class BillPlanTest {
    @Test fun endOfMonthKeepsItsDay() {
        val b = BillPlan(1000, d("2027-01-31"), BillFrequency.MONTHLY)
        assertEquals(d("2027-02-28"), b.dueAfter(b.nextDue))
        assertEquals(d("2027-03-31"), b.dueAfter(d("2027-02-28")))
    }

    @Test fun yearlyLeapDay() {
        val b = BillPlan(1000, d("2028-02-29"), BillFrequency.YEARLY)
        assertEquals(d("2029-02-28"), b.dueAfter(b.nextDue))
    }

    @Test fun dueThroughCountsOverdueAndWeekly() {
        assertEquals(4, BillPlan(1, d("2026-12-10"), BillFrequency.WEEKLY).dueThrough(d("2026-12-31")).size)
        assertEquals(2, BillPlan(1, d("2026-11-10"), BillFrequency.MONTHLY).dueThrough(d("2026-12-31")).size)
        assertEquals(0, BillPlan(1, d("2027-01-01"), BillFrequency.MONTHLY).dueThrough(d("2026-12-31")).size)
    }
}

class LeftToSpendTest {
    private val today = d("2026-12-22")
    private fun summary(vararg items: SpendItem) = Summaries.month(items.toList(), YearMonth.of(2026, 12), "LKR")
    private fun spend(minor: Long) = SpendItem(YearMonth.of(2026, 12), "Dining", "X", minor, "LKR")

    @Test fun incomeMinusEverything() {
        val r = LeftToSpend.compute(today, summary(spend(40_000)), 200_000,
            listOf(BillPlan(20_000, d("2026-12-28"), BillFrequency.MONTHLY), BillPlan(99_000, d("2027-01-03"), BillFrequency.MONTHLY)),
            listOf(GoalPlan(30_000, d("2027-02-01"), emptyList())))!!
        assertEquals(130_000, r.leftMinor)
        assertEquals(10, r.daysLeft)
        assertEquals(13_000, r.perDayMinor)
    }

    @Test fun recordedIncomeIsUsedWhenLarger() =
        assertEquals(300_000, LeftToSpend.compute(today, summary(spend(-300_000)), 200_000, emptyList(), emptyList())!!.leftMinor)

    @Test fun overspentIsNegativeWithZeroPerDay() {
        val r = LeftToSpend.compute(today, summary(spend(5_000)), 1_000, emptyList(), emptyList())!!
        assertEquals(-4_000, r.leftMinor); assertEquals(0, r.perDayMinor)
    }

    @Test fun unknownIncome() = assertNull(LeftToSpend.compute(today, summary(spend(5_000)), 0, emptyList(), emptyList()))
}

class CheckInStreakTest {
    @Test fun countsDaysInARow() {
        var s = CheckInStreak().checkIn(d("2026-12-01")).checkIn(d("2026-12-02")).checkIn(d("2026-12-02"))
        assertEquals(2, s.count)
        assertEquals(2, s.current(d("2026-12-03")))
        assertEquals(0, s.current(d("2026-12-04")))
        s = s.checkIn(d("2026-12-05"))
        assertEquals(1, s.count); assertEquals(2, s.best)
    }

    @Test fun reminders() {
        assertFalse(CheckInStreak().remindOn(d("2026-12-01")))
        val s = CheckInStreak().checkIn(d("2026-12-01"))
        assertFalse(s.remindOn(d("2026-12-01")))
        assertTrue(s.remindOn(d("2026-12-02")))
        assertFalse(s.remindOn(d("2026-12-09")))
    }
}

class WeeklyRecapTest {
    private fun tx(day: String, minor: Long, cat: String = "Dining", cur: String = "LKR", kind: TxKind = TxKind.SPEND) =
        d(day).let { DatedItem(it, SpendItem(YearMonth.from(it), cat, "M$minor", minor, cur, kind)) }

    @Test fun picksTheWeek() {
        assertEquals(d("2026-12-21"), WeeklyRecap.weekFor(d("2026-12-27"))) // Sunday: this week
        assertEquals(d("2026-12-21"), WeeklyRecap.weekFor(d("2026-12-28"))) // Monday: last week
        assertEquals(d("2026-12-14"), WeeklyRecap.weekFor(d("2026-12-26")))
    }

    @Test fun totals() {
        val items = listOf(tx("2026-12-21", 100), tx("2026-12-27", 300, "Fuel"), tx("2026-12-20", 200), tx("2026-12-28", 999),
            tx("2026-12-22", 777, cur = "USD"), tx("2026-12-22", 777, kind = TxKind.CASH_IN), tx("2026-12-23", -50))
        val r = WeeklyRecap.build(items, d("2026-12-21"), "LKR")!!
        assertEquals(400, r.totalMinor); assertEquals(200, r.previousMinor); assertEquals(100, r.changePercent)
        assertEquals(5, r.noSpendDays); assertEquals("Fuel" to 300L, r.topCategories.first()); assertEquals(300, r.biggest!!.item.amountMinor)
        assertNull(WeeklyRecap.build(items, d("2026-10-05"), "LKR"))
    }
}

class DbMigration3Test {
    @Test fun renamesRemittanceEverywhere() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            c.createStatement().use { st ->
                st.execute("CREATE TABLE transactions (id INTEGER PRIMARY KEY, category TEXT NOT NULL)")
                st.execute("CREATE TABLE merchant_rules (merchantKey TEXT PRIMARY KEY, category TEXT NOT NULL)")
                st.execute("CREATE TABLE budgets (category TEXT PRIMARY KEY, limitMinor INTEGER NOT NULL)")
                st.execute("CREATE TABLE categories (name TEXT PRIMARY KEY, sortOrder INTEGER NOT NULL)")
                val old = "Remittance to Sri Lanka"
                st.execute("INSERT INTO transactions VALUES (1, '$old'), (2, 'Dining')")
                st.execute("INSERT INTO merchant_rules VALUES ('x', '$old')")
                st.execute("INSERT INTO budgets VALUES ('$old', 500)")
                st.execute("INSERT INTO categories VALUES ('$old', 0), ('Remittance', 5)")
                DbMigrations.V2_TO_V3.forEach { st.execute(it) }
                fun one(sql: String) = st.executeQuery(sql).use { it.next(); it.getString(1) }
                assertEquals("Remittance", one("SELECT category FROM transactions WHERE id = 1"))
                assertEquals("Remittance", one("SELECT category FROM merchant_rules"))
                assertEquals("500", one("SELECT limitMinor FROM budgets WHERE category = 'Remittance'"))
                assertEquals("1", one("SELECT COUNT(*) FROM categories"))
                st.execute("INSERT INTO goals (name, targetMinor, currency, createdAt) VALUES ('G', 1, 'LKR', 0)")
                st.execute("INSERT INTO goal_entries (goalId, epochDay, amountMinor) VALUES (1, 1, 1)")
                st.execute("INSERT INTO bills (name, amountMinor, currency, category, frequency, nextDueEpochDay, anchorDay) VALUES ('B', 1, 'LKR', 'Other', 'MONTHLY', 1, 1)")
            }
        }
    }
}
