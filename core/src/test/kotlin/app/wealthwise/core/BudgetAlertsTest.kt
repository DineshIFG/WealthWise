package app.wealthwise.core

import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BudgetAlertsTest {
    private val dec = YearMonth.of(2026, 12)

    private fun status(cat: String, spent: Long, limit: Long, cur: String = "AED", month: YearMonth = dec) =
        BudgetStatus(cat, month, Money(limit, cur), Money(spent, cur))

    @Test fun nothingBelowEightyPercent() {
        val c = BudgetAlerts.check(listOf(status("Groceries", 79_99, 100_00)), emptySet())
        assertTrue(c.alerts.isEmpty())
        assertTrue(c.newKeys.isEmpty())
    }

    @Test fun nearAtExactlyEightyPercent() {
        val c = BudgetAlerts.check(listOf(status("Groceries", 80_00, 100_00)), emptySet())
        assertEquals(listOf(BudgetAlerts.Threshold.NEAR), c.alerts.map { it.threshold })
        assertEquals(setOf("2026-12|80|Groceries"), c.newKeys)
    }

    @Test fun overAtExactlyTheLimit() {
        val c = BudgetAlerts.check(listOf(status("Groceries", 100_00, 100_00)), setOf("2026-12|80|Groceries"))
        assertEquals(listOf(BudgetAlerts.Threshold.OVER), c.alerts.map { it.threshold })
        assertEquals(setOf("2026-12|100|Groceries"), c.newKeys)
    }

    @Test fun jumpingPastBothGivesOneAlertAndMarksBoth() {
        val c = BudgetAlerts.check(listOf(status("Raffles & draws", 300_00, 200_00)), emptySet())
        assertEquals(1, c.alerts.size)
        assertEquals(BudgetAlerts.Threshold.OVER, c.alerts.single().threshold)
        assertEquals(setOf("2026-12|80|Raffles & draws", "2026-12|100|Raffles & draws"), c.newKeys)
    }

    @Test fun noRepeatsInTheSameMonth() {
        val first = BudgetAlerts.check(listOf(status("Groceries", 85_00, 100_00)), emptySet())
        val again = BudgetAlerts.check(listOf(status("Groceries", 90_00, 100_00)), first.newKeys)
        assertTrue(again.alerts.isEmpty())
        assertTrue(again.newKeys.isEmpty())
        val sent = first.newKeys + BudgetAlerts.check(listOf(status("Groceries", 120_00, 100_00)), first.newKeys).newKeys
        assertTrue(BudgetAlerts.check(listOf(status("Groceries", 150_00, 100_00)), sent).alerts.isEmpty())
    }

    @Test fun newMonthAlertsAgain() {
        val sent = BudgetAlerts.check(listOf(status("Groceries", 90_00, 100_00)), emptySet()).newKeys
        val jan = YearMonth.of(2027, 1)
        val c = BudgetAlerts.check(listOf(status("Groceries", 90_00, 100_00, month = jan)), sent)
        assertEquals(1, c.alerts.size)
        assertEquals(setOf("2027-01|80|Groceries"), BudgetAlerts.keepMonth(sent + c.newKeys, jan))
    }

    @Test fun noLimitNoAlert() {
        assertTrue(BudgetAlerts.check(listOf(status("Groceries", 50_00, 0)), emptySet()).alerts.isEmpty())
        assertFalse(BudgetAlerts.reached(0, 0, BudgetAlerts.Threshold.NEAR))
    }

    @Test fun eachCategoryOnItsOwn() {
        val c = BudgetAlerts.check(
            listOf(status("Groceries", 85_00, 100_00), status("Dining", 10_00, 100_00), status("Transport", 110_00, 100_00)),
            emptySet(),
        )
        assertEquals(listOf("Groceries" to BudgetAlerts.Threshold.NEAR, "Transport" to BudgetAlerts.Threshold.OVER), c.alerts.map { it.category to it.threshold })
    }

    @Test fun textUsesAppCurrencyAndNoOtherData() {
        val near = BudgetAlerts.check(listOf(status("Groceries", 1_275_00, 1_500_00)), emptySet()).alerts.single()
        assertEquals("Groceries budget at 85%", near.title)
        assertEquals("AED 1,275.00 of AED 1,500.00 spent this month. AED 225.00 left.", near.body)
        val over = BudgetAlerts.check(listOf(status("Groceries", 1_620_00, 1_500_00, cur = "LKR")), emptySet()).alerts.single()
        assertEquals("Groceries budget exceeded", over.title)
        assertEquals("LKR 1,620.00 spent of LKR 1,500.00 this month. Over by LKR 120.00.", over.body)
        val yen = BudgetAlerts.check(listOf(status("Dining", 9_000_00, 10_000_00, cur = "JPY")), emptySet()).alerts.single()
        assertEquals("JPY 9,000 of JPY 10,000 spent this month. JPY 1,000 left.", yen.body)
    }

    @Test fun worksWithSummariesBudgets() {
        val items = listOf(
            SpendItem(dec, "Groceries", "Carrefour", 90_00),
            SpendItem(dec, "Groceries", "Keells", 99_900, "LKR"), // other currency: not counted
            SpendItem(dec, "Cash withdrawal", "ATM", 500_00, kind = TxKind.CASH_IN),
        )
        val statuses = Summaries.budgets(items, dec, mapOf("Groceries" to 100_00L, "Cash withdrawal" to 100_00L), "AED")
        val c = BudgetAlerts.check(statuses, emptySet())
        assertEquals(listOf("Groceries"), c.alerts.map { it.category })
    }
}
