import XCTest
@testable import WealthWiseCore

final class BusinessTests: XCTestCase {
    private let dec = YearMonth(2026, 12)

    private func tx(_ day: Int, _ minor: Int64, purpose: Purpose = .business, kind: TxKind = .spend, wallet: Wallet = .cash,
                    category: String = "Stock & supplies", currency: String = "LKR") -> DatedItem {
        DatedItem(LocalDate(2026, 12, day), SpendItem(month: dec, category: category, merchant: "X", amountMinor: minor,
                                                      currency: currency, kind: kind, wallet: wallet, purpose: purpose))
    }

    private var day: [DatedItem] {
        [
            tx(10, 100_00, kind: .cashIn), // float
            tx(10, -500_00, category: "Sales"),
            tx(10, -200_00, wallet: .bank, category: "Sales"),
            tx(10, 300_00),
            tx(10, 150_00, kind: .drawing),
            tx(10, 40_00, purpose: .personal, category: "Dining"),
        ]
    }

    func testCashIsKeptApart() {
        let items = day.map(\.item)
        XCTAssertEqual(CashWallet.balance(items, currency: "LKR", purpose: .business), 150_00)
        XCTAssertEqual(CashWallet.balance(items, currency: "LKR"), 110_00)
        XCTAssertTrue(CashWallet.hasActivity([day[4].item]))
        XCTAssertFalse(CashWallet.hasActivity([day[1].item]))
    }

    func testHouseholdSeesProfitAsIncome() {
        let s = Summaries.month(day.map(\.item), dec, currency: "LKR")
        XCTAssertEqual(s.totalMinor, 40_00)
        XCTAssertEqual(s.incomeMinor, 400_00)
        XCTAssertEqual(s.byCategory.map(\.name), ["Dining"])
        XCTAssertEqual(s.cashInMinor, 0)
        XCTAssertEqual(Summaries.budgets(day.map(\.item), dec, limits: ["Stock & supplies": 1], currency: "LKR").first?.spent.minor, 0)
        XCTAssertEqual(WeeklyRecap.build(day, start: LocalDate(2026, 12, 7), currency: "LKR")?.totalMinor, 40_00)
    }

    func testReport() {
        let items = day + [tx(3, -100_00), tx(12, 50_00, category: "Wages"), tx(12, -9, currency: "USD")]
        let r = BusinessReport.week(items, monday: LocalDate(2026, 12, 7), currency: "LKR")
        XCTAssertEqual(r.incomeMinor, 700_00)
        XCTAssertEqual(r.costMinor, 350_00)
        XCTAssertEqual(r.profitMinor, 350_00)
        XCTAssertEqual(r.drawnMinor, 150_00)
        XCTAssertEqual(r.previousProfitMinor, 100_00)
        XCTAssertEqual(r.byDay.count, 7)
        XCTAssertEqual(r.bestDay?.date, LocalDate(2026, 12, 10))
        XCTAssertEqual(r.bestDay?.minor, 400_00)
        XCTAssertEqual(r.costsByCategory.map(\.name), ["Stock & supplies", "Wages"])
        let empty = BusinessReport.month([], dec, currency: "LKR")
        XCTAssertTrue(empty.isEmpty)
        XCTAssertNil(empty.bestDay)
        XCTAssertNil(empty.previousProfitMinor)
        XCTAssertEqual(empty.byDay.count, 31)
    }

    func testAverageDay() {
        let items = [tx(1, -1000_00), tx(5, 300_00), tx(11, -999_00), tx(3, 50_00, purpose: .personal)]
        XCTAssertNil(AverageDay.of(items, today: LocalDate(2026, 12, 7), currency: "LKR"))
        XCTAssertEqual(AverageDay.of(items, today: LocalDate(2026, 12, 11), currency: "LKR"), AverageDay(perDayMinor: 70_00, days: 10))
        XCTAssertEqual(AverageDay.of(items, today: LocalDate(2027, 1, 5), currency: "LKR")?.days, 30)
        XCTAssertEqual(AverageDay.of([tx(1, 5_00)], today: LocalDate(2026, 12, 20), currency: "LKR")?.perDayMinor, 0)
    }

    func testLeftToSpendFromTheAverage() {
        let s = Summaries.month([tx(10, -1000_00).item], dec, currency: "LKR")
        let l = LeftToSpend.compute(today: LocalDate(2026, 12, 22), summary: s, plannedIncomeMinor: 99_999_00, bills: [], goals: [],
                                    average: AverageDay(perDayMinor: 50_00, days: 30))
        XCTAssertEqual(l?.incomeMinor, 1450_00)
        XCTAssertEqual(l?.perDayMinor, 145_00)
    }

    func testSetAside() {
        func bill(_ f: BillFrequency) -> Int64 { BillPlan(amountMinor: 300_00, nextDue: LocalDate(2026, 12, 31), frequency: f).perDayMinor }
        XCTAssertEqual(bill(.monthly), 10_00)
        XCTAssertEqual(bill(.weekly), 4286)
        XCTAssertEqual(bill(.yearly), 83)
    }

    func testCreditBook() {
        XCTAssertEqual(CreditAction.gave.signed(500), 500)
        XCTAssertEqual(CreditAction.theyPaid.signed(500), -500)
        XCTAssertEqual(CreditAction.took.signed(500), -500)
        XCTAssertEqual(CreditAction.iPaid.signed(500), 500)
        XCTAssertEqual(CreditAction.suggested(1), .theyPaid)
        XCTAssertEqual(CreditAction.suggested(-1), .iPaid)
        XCTAssertNil(CreditMoney.effect(.gave, 500, loan: false, wallet: .cash))
        XCTAssertEqual(CreditMoney.effect(.theyPaid, 500, loan: false, wallet: .bank), CreditMoney.Effect(kind: .spend, amountMinor: -500))
        XCTAssertEqual(CreditMoney.effect(.iPaid, 500, loan: false, wallet: .cash), CreditMoney.Effect(kind: .spend, amountMinor: 500))
        XCTAssertEqual(CreditMoney.effect(.gave, 500, loan: true, wallet: .cash), CreditMoney.Effect(kind: .cashIn, amountMinor: -500))
        XCTAssertEqual(CreditMoney.effect(.theyPaid, 500, loan: true, wallet: .cash), CreditMoney.Effect(kind: .cashIn, amountMinor: 500))
        XCTAssertNil(CreditMoney.effect(.theyPaid, 500, loan: true, wallet: .bank))
        XCTAssertNil(CreditMoney.effect(.theyPaid, 500, loan: false, wallet: nil))
    }

    func testPurposeInBackups() {
        let row = CsvExporter.Row(date: LocalDate(2026, 12, 1), amountMinor: -5000, currency: "LKR", merchant: "Sales", category: "Sales",
                                  source: nil, messageId: nil, description: nil, purpose: .business)
        XCTAssertEqual(CsvImporter.parse(CsvExporter.csv([row])).transactions.first?.purpose, .business)
        XCTAssertNil(CsvImporter.parse("date,amount\n2026-12-01,10\n").transactions.first?.purpose)
    }
}
