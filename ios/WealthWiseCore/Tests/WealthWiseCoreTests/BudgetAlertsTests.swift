import XCTest
@testable import WealthWiseCore

/// Mirrors core/src/test/kotlin/app/wealthwise/core/BudgetAlertsTest.kt.
final class BudgetAlertsTests: XCTestCase {
    private let dec = YearMonth(2026, 12)

    private func status(_ cat: String, _ spent: Int64, _ limit: Int64, cur: String = "AED", month: YearMonth? = nil) -> BudgetStatus {
        BudgetStatus(category: cat, month: month ?? dec, limit: Money(limit, cur), spent: Money(spent, cur))
    }

    func testNothingBelowEightyPercent() {
        let c = BudgetAlerts.check([status("Groceries", 7_999, 10_000)], sent: [])
        XCTAssertTrue(c.alerts.isEmpty)
        XCTAssertTrue(c.newKeys.isEmpty)
    }

    func testNearAtExactlyEightyPercent() {
        let c = BudgetAlerts.check([status("Groceries", 8_000, 10_000)], sent: [])
        XCTAssertEqual(c.alerts.map(\.threshold), [.near])
        XCTAssertEqual(c.newKeys, ["2026-12|80|Groceries"])
    }

    func testOverAtExactlyTheLimit() {
        let c = BudgetAlerts.check([status("Groceries", 10_000, 10_000)], sent: ["2026-12|80|Groceries"])
        XCTAssertEqual(c.alerts.map(\.threshold), [.over])
        XCTAssertEqual(c.newKeys, ["2026-12|100|Groceries"])
    }

    func testJumpingPastBothGivesOneAlertAndMarksBoth() {
        let c = BudgetAlerts.check([status("Raffles & draws", 30_000, 20_000)], sent: [])
        XCTAssertEqual(c.alerts.count, 1)
        XCTAssertEqual(c.alerts.first?.threshold, .over)
        XCTAssertEqual(c.newKeys, ["2026-12|80|Raffles & draws", "2026-12|100|Raffles & draws"])
    }

    func testNoRepeatsInTheSameMonth() {
        let first = BudgetAlerts.check([status("Groceries", 8_500, 10_000)], sent: [])
        let again = BudgetAlerts.check([status("Groceries", 9_000, 10_000)], sent: first.newKeys)
        XCTAssertTrue(again.alerts.isEmpty)
        XCTAssertTrue(again.newKeys.isEmpty)
        let sent = first.newKeys.union(BudgetAlerts.check([status("Groceries", 12_000, 10_000)], sent: first.newKeys).newKeys)
        XCTAssertTrue(BudgetAlerts.check([status("Groceries", 15_000, 10_000)], sent: sent).alerts.isEmpty)
    }

    func testNewMonthAlertsAgain() {
        let sent = BudgetAlerts.check([status("Groceries", 9_000, 10_000)], sent: []).newKeys
        let jan = YearMonth(2027, 1)
        let c = BudgetAlerts.check([status("Groceries", 9_000, 10_000, month: jan)], sent: sent)
        XCTAssertEqual(c.alerts.count, 1)
        XCTAssertEqual(BudgetAlerts.keepMonth(sent.union(c.newKeys), jan), ["2027-01|80|Groceries"])
    }

    func testNoLimitNoAlert() {
        XCTAssertTrue(BudgetAlerts.check([status("Groceries", 5_000, 0)], sent: []).alerts.isEmpty)
        XCTAssertFalse(BudgetAlerts.reached(0, 0, .near))
    }

    func testEachCategoryOnItsOwn() {
        let c = BudgetAlerts.check([status("Groceries", 8_500, 10_000), status("Dining", 1_000, 10_000), status("Transport", 11_000, 10_000)], sent: [])
        XCTAssertEqual(c.alerts.map(\.category), ["Groceries", "Transport"])
        XCTAssertEqual(c.alerts.map(\.threshold), [.near, .over])
    }

    func testTextUsesAppCurrencyAndNoOtherData() {
        let near = BudgetAlerts.check([status("Groceries", 127_500, 150_000)], sent: []).alerts[0]
        XCTAssertEqual(near.title, "Groceries budget at 85%")
        XCTAssertEqual(near.body, "AED 1,275.00 of AED 1,500.00 spent this month. AED 225.00 left.")
        let over = BudgetAlerts.check([status("Groceries", 162_000, 150_000, cur: "LKR")], sent: []).alerts[0]
        XCTAssertEqual(over.title, "Groceries budget exceeded")
        XCTAssertEqual(over.body, "LKR 1,620.00 spent of LKR 1,500.00 this month. Over by LKR 120.00.")
        let yen = BudgetAlerts.check([status("Dining", 900_000, 1_000_000, cur: "JPY")], sent: []).alerts[0]
        XCTAssertEqual(yen.body, "JPY 9,000 of JPY 10,000 spent this month. JPY 1,000 left.")
    }

    func testWorksWithSummariesBudgets() {
        let items = [
            SpendItem(month: dec, category: "Groceries", merchant: "Carrefour", amountMinor: 9_000, currency: "AED", kind: .spend, wallet: .bank),
            SpendItem(month: dec, category: "Groceries", merchant: "Keells", amountMinor: 99_900, currency: "LKR", kind: .spend, wallet: .bank),
            SpendItem(month: dec, category: "Cash withdrawal", merchant: "ATM", amountMinor: 50_000, currency: "AED", kind: .cashIn, wallet: .bank),
        ]
        let statuses = Summaries.budgets(items, dec, limits: ["Groceries": 10_000, "Cash withdrawal": 10_000], currency: "AED")
        XCTAssertEqual(BudgetAlerts.check(statuses, sent: []).alerts.map(\.category), ["Groceries"])
    }
}
