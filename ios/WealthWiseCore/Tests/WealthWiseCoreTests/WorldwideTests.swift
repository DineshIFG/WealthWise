import XCTest
@testable import WealthWiseCore

final class WorldwideTests: XCTestCase {
    func testDecimalCommaAndThousands() {
        XCTAssertEqual(AmountParser.toMinor("12,50"), 1250)
        XCTAssertEqual(AmountParser.toMinor("1.234,50"), 123_450)
        XCTAssertEqual(AmountParser.toMinor("1,500"), 150_000)
        XCTAssertEqual(AmountParser.toMinor("1,234,567"), 123_456_700)
        XCTAssertEqual(AmountParser.toMinor("1,23,456.78"), 12_345_678)
        XCTAssertEqual(AmountParser.toMinor("12.500"), 1250)
        XCTAssertEqual(AmountParser.toMinor("50.000", dotThousands: true), 5_000_000)
        XCTAssertNil(AmountParser.toMinor("."))
        XCTAssertNil(AmountParser.toMinor("99999999999999999999"))
        for v: Int64 in [150_050, 150_000, 5, -1205] { XCTAssertEqual(AmountParser.toMinor(AmountParser.toInput(v)), v) }
    }

    private func check(_ text: String, _ minor: Int64, _ currency: String, app: String = "USD", line: UInt = #line) {
        XCTAssertEqual(EmailAmounts.first(text, appCurrency: app), Money(minor, currency), line: line)
    }

    func testCodesAndSigns() {
        check("used for LKR 2,450.00 at KEELLS", 245_000, "LKR")
        check("You paid $12.99 to Netflix", 1299, "USD")
        check("You paid $12.99 to Netflix", 1299, "AUD", app: "AUD")
        check("You paid US$12.99 to Netflix", 1299, "USD", app: "AUD")
        check("Rs.500 debited", 50_000, "INR", app: "INR")
        check("Rs. 500.00 debited", 50_000, "LKR", app: "AED")
        check("£4.50 at Tesco", 450, "GBP")
        check("Zahlung 1.234,50 € an Lidl", 123_450, "EUR")
        check("Paiement de 1 234,50 EUR", 123_450, "EUR")
        check("Rp 50.000 di Grab", 5_000_000, "IDR", app: "IDR")
        check("50.000 VND", 5_000_000, "VND")
        check("KWD 12.500 spent", 1250, "KWD", app: "KWD")
        check("₦100.00 debit", 10_000, "NGN")
        check("TRY 200.00 harcama", 20_000, "TRY", app: "TRY")
        XCTAssertNil(EmailAmounts.first("TOP 10 offers, ALL 5 items", appCurrency: "USD"))
        XCTAssertNil(EmailAmounts.first("Order 12345 shipped", appCurrency: "USD"))
    }

    func testCurrencies() {
        for (country, code) in ["LK": "LKR", "AE": "AED", "IN": "INR", "US": "USD", "DE": "EUR", "GB": "GBP", "NG": "NGN", "id": "IDR"] {
            XCTAssertEqual(Currencies.forCountry(country), code)
        }
        XCTAssertNil(Currencies.forCountry(nil))
        XCTAssertNil(Currencies.forCountry(""))
        XCTAssertEqual(Set(Currencies.all.map(\.code)).count, Currencies.all.count)
        XCTAssertTrue(Currencies.search("sri").contains { $0.code == "LKR" })
        XCTAssertEqual(Currencies.search("lkr").map(\.code), ["LKR"])
    }

    func testCategories() {
        let c = Categorizer()
        XCTAssertEqual(c.categorize("Beauty Treatment Centre"), "Other")
        XCTAssertEqual(c.categorize("SriLankan Airlines"), "Travel")
        XCTAssertEqual(c.categorize("Transfer International"), "Transfers")
        XCTAssertEqual(c.categorize("Transfer in"), "Income")
        XCTAssertEqual(c.categorize("ATM Main Street"), "Cash withdrawal")
        XCTAssertEqual(c.categorize("TESCO STORES 1234"), "Groceries")
    }
}

final class PlanningTests: XCTestCase {
    private let dec = YearMonth(2026, 12)

    func testGoal() {
        let g = GoalPlan(targetMinor: 300_000, targetDate: LocalDate(2027, 2, 10),
                         entries: [GoalDeposit(LocalDate(2026, 11, 5), 60_000), GoalDeposit(LocalDate(2026, 12, 2), 30_000)])
        XCTAssertEqual(g.savedMinor, 90_000)
        XCTAssertEqual(g.needed(in: dec), 80_000)
        XCTAssertEqual(g.reserved(in: dec), 80_000)
        XCTAssertEqual(GoalPlan(targetMinor: 100_000, targetDate: LocalDate(2026, 10, 1), entries: []).needed(in: dec), 100_000)
        XCTAssertEqual(GoalPlan(targetMinor: 100_000, targetDate: nil, entries: [GoalDeposit(LocalDate(2026, 12, 2), -5)]).reserved(in: dec), 0)
    }

    func testBill() {
        let b = BillPlan(amountMinor: 1, nextDue: LocalDate(2027, 1, 31), frequency: .monthly)
        XCTAssertEqual(b.due(after: b.nextDue), LocalDate(2027, 2, 28))
        XCTAssertEqual(b.due(after: LocalDate(2027, 2, 28)), LocalDate(2027, 3, 31))
        XCTAssertEqual(BillPlan(amountMinor: 1, nextDue: LocalDate(2028, 2, 29), frequency: .yearly).due(after: LocalDate(2028, 2, 29)),
                       LocalDate(2029, 2, 28))
        XCTAssertEqual(BillPlan(amountMinor: 1, nextDue: LocalDate(2026, 12, 10), frequency: .weekly).due(through: dec.lastDay).count, 4)
    }

    func testLeftToSpend() {
        let items = [SpendItem(month: dec, category: "Dining", merchant: "X", amountMinor: 40_000, currency: "LKR")]
        let s = Summaries.month(items, dec, currency: "LKR")
        let r = LeftToSpend.compute(today: LocalDate(2026, 12, 22), summary: s, plannedIncomeMinor: 200_000,
                                    bills: [BillPlan(amountMinor: 20_000, nextDue: LocalDate(2026, 12, 28), frequency: .monthly)],
                                    goals: [GoalPlan(targetMinor: 30_000, targetDate: LocalDate(2027, 2, 1), entries: [])])
        XCTAssertEqual(r?.leftMinor, 130_000)
        XCTAssertEqual(r?.perDayMinor, 13_000)
        XCTAssertNil(LeftToSpend.compute(today: LocalDate(2026, 12, 22), summary: s, plannedIncomeMinor: 0, bills: [], goals: []))
    }

    func testStreak() {
        var s = CheckInStreak().checkIn(LocalDate(2026, 12, 1)).checkIn(LocalDate(2026, 12, 2)).checkIn(LocalDate(2026, 12, 2))
        XCTAssertEqual(s.current(LocalDate(2026, 12, 3)), 2)
        XCTAssertEqual(s.current(LocalDate(2026, 12, 4)), 0)
        XCTAssertTrue(s.remind(on: LocalDate(2026, 12, 3)))
        XCTAssertFalse(s.remind(on: LocalDate(2026, 12, 10)))
        s = s.checkIn(LocalDate(2026, 12, 5))
        XCTAssertEqual(s.count, 1)
        XCTAssertEqual(s.best, 2)
    }

    func testRecap() {
        XCTAssertEqual(WeeklyRecap.week(for: LocalDate(2026, 12, 27)), LocalDate(2026, 12, 21))
        XCTAssertEqual(WeeklyRecap.week(for: LocalDate(2026, 12, 28)), LocalDate(2026, 12, 21))
        XCTAssertEqual(WeeklyRecap.week(for: LocalDate(2026, 12, 26)), LocalDate(2026, 12, 14))
        func tx(_ day: Int, _ minor: Int64, _ category: String = "Dining", _ currency: String = "LKR") -> DatedItem {
            DatedItem(LocalDate(2026, 12, day), SpendItem(month: dec, category: category, merchant: "M", amountMinor: minor, currency: currency))
        }
        let items = [tx(21, 100), tx(27, 300, "Fuel"), tx(20, 200), tx(28, 999), tx(22, 777, "Dining", "USD"), tx(23, -50)]
        let r = WeeklyRecap.build(items, start: LocalDate(2026, 12, 21), currency: "LKR")
        XCTAssertEqual(r?.totalMinor, 400)
        XCTAssertEqual(r?.changePercent, 100)
        XCTAssertEqual(r?.noSpendDays, 5)
        XCTAssertEqual(r?.topCategories.first?.name, "Fuel")
        XCTAssertNil(WeeklyRecap.build(items, start: LocalDate(2026, 10, 5), currency: "LKR"))
    }
}
