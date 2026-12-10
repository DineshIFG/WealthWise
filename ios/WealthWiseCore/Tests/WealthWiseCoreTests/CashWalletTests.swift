import XCTest
@testable import WealthWiseCore

/// Mirrors core/src/test/kotlin/app/wealthwise/core/CashWalletTest.kt.
final class CashWalletTests: XCTestCase {
    private let dec = YearMonth(2026, 12)

    private var items: [SpendItem] {
        [
            // ATM withdrawal of 500 moved to cash: not spending.
            SpendItem(month: dec, category: "Cash withdrawal", merchant: "ATM - Mall", amountMinor: 50_000, currency: "AED", kind: .cashIn, wallet: .bank),
            // Cash payments from that money: spending, paid from the wallet.
            SpendItem(month: dec, category: "Groceries", merchant: "Corner shop", amountMinor: 12_000, currency: "AED", kind: .spend, wallet: .cash),
            SpendItem(month: dec, category: "Dining", merchant: "Cafeteria", amountMinor: 3_000, currency: "AED", kind: .spend, wallet: .cash),
            // A card purchase: spending from the bank, does not touch cash.
            SpendItem(month: dec, category: "Groceries", merchant: "Carrefour", amountMinor: 20_000, currency: "AED", kind: .spend, wallet: .bank),
        ]
    }

    func testWithdrawalIsNotCountedTwice() {
        let s = Summaries.month(items, dec, currency: "AED")
        XCTAssertEqual(s.totalMinor, 35_000)
        XCTAssertEqual(s.cashInMinor, 50_000)
        XCTAssertEqual(s.cashSpentMinor, 15_000)
        XCTAssertFalse(s.byCategory.contains { $0.name == "Cash withdrawal" })
    }

    func testBalanceIsWithdrawnMinusCashSpent() {
        XCTAssertEqual(CashWallet.balance(items, currency: "AED"), 35_000)
        XCTAssertEqual(CashWallet.balance(items, currency: "LKR"), 0)
    }

    func testCashRefundGoesBackToWallet() {
        let more = items + [SpendItem(month: dec, category: "Dining", merchant: "Cafeteria", amountMinor: -1_000, currency: "AED", kind: .spend, wallet: .cash)]
        XCTAssertEqual(CashWallet.balance(more, currency: "AED"), 36_000)
    }

    func testWithdrawalAsSpendingWhenSettingIsOff() {
        let asSpend = items.map { i in
            i.kind == .cashIn
                ? SpendItem(month: i.month, category: i.category, merchant: i.merchant, amountMinor: i.amountMinor, currency: i.currency, kind: .spend, wallet: i.wallet)
                : i
        }
        XCTAssertEqual(Summaries.month(asSpend, dec, currency: "AED").totalMinor, 85_000)
        XCTAssertEqual(CashWallet.balance(asSpend, currency: "AED"), -15_000)
    }

    func testBudgetsIgnoreCashInAndOtherCurrencies() {
        let more = items + [SpendItem(month: dec, category: "Groceries", merchant: "Keells", amountMinor: 99_900, currency: "LKR")]
        let b = Summaries.budgets(more, dec, limits: ["Groceries": 40_000, "Cash withdrawal": 10_000], currency: "AED")
        XCTAssertEqual(b.first { $0.category == "Groceries" }?.spent.minor, 32_000)
        XCTAssertEqual(b.first { $0.category == "Cash withdrawal" }?.spent.minor, 0)
    }

    func testOtherCurrenciesAreListedNotAdded() {
        let more = items + [SpendItem(month: dec, category: "Groceries", merchant: "Keells", amountMinor: 99_900, currency: "LKR")]
        let s = Summaries.month(more, dec, currency: "AED")
        XCTAssertEqual(s.totalMinor, 35_000)
        XCTAssertEqual(s.otherCurrencies, [NamedTotal(name: "LKR", minor: 99_900)])
    }

    func testAtmWithdrawalFollowsSetting() {
        XCTAssertEqual(CashRules.resolveKind(nil, category: "Cash withdrawal", amountMinor: 50_000, wallet: .bank, treatAtmAsCash: true), .cashIn)
        XCTAssertEqual(CashRules.resolveKind(nil, category: "Cash withdrawal", amountMinor: 50_000, wallet: .bank, treatAtmAsCash: false), .spend)
        XCTAssertEqual(CashRules.resolveKind(.spend, category: "Cash withdrawal", amountMinor: 50_000, wallet: .bank, treatAtmAsCash: true), .spend)
        XCTAssertEqual(CashRules.resolveKind(nil, category: "Cash withdrawal", amountMinor: -50_000, wallet: .bank, treatAtmAsCash: true), .spend)
        XCTAssertEqual(CashRules.resolveKind(nil, category: "Cash withdrawal", amountMinor: 50_000, wallet: .cash, treatAtmAsCash: true), .spend)
    }

    func testGenericAtmAlertIsTaggedAsWithdrawal() throws {
        let email = EmailMessage(id: "a1", from: "Bank <alerts@bank.lk>", subject: "ATM Cash Withdrawal",
                                 body: "LKR 10,000.00 was withdrawn from your account at ATM COLOMBO 03 on 04/12/2026.", date: LocalDate(2026, 12, 4))
        let t = try XCTUnwrap(EmailParsers.parse(email))
        XCTAssertEqual(t.category, "Cash withdrawal")
        XCTAssertEqual(t.merchant, "ATM withdrawal")
        XCTAssertEqual(t.amount.minor, 1_000_000)
    }

    func testCurrencyFormatting() {
        XCTAssertEqual(Money.format(123_450, "AED"), "AED 1,234.50")
        XCTAssertEqual(Money.format(123_450, "JPY"), "JPY 1,235")
        XCTAssertEqual(Currencies.normalize(" lkr "), "LKR")
        XCTAssertNil(Currencies.normalize("Rs."))
    }

    func testCsvRoundTripsCashWalletAndAccount() {
        let rows = [
            CsvExporter.Row(date: LocalDate(2026, 12, 1), amountMinor: 50_000, currency: "AED", merchant: "ATM withdrawal",
                            category: "Cash withdrawal", source: nil, messageId: nil, description: nil, kind: .cashIn, account: "me@gmail.com"),
            CsvExporter.Row(date: LocalDate(2026, 12, 2), amountMinor: 1_500, currency: "AED", merchant: "Tea shop",
                            category: "Dining", source: nil, messageId: nil, description: nil, wallet: .cash),
        ]
        let back = CsvImporter.parse(CsvExporter.csv(rows)).transactions
        XCTAssertEqual(back[0].kind, .cashIn)
        XCTAssertEqual(back[0].account, "me@gmail.com")
        XCTAssertEqual(back[1].wallet, .cash)
        XCTAssertEqual(back[1].kind, .spend)
    }

    func testOldBackupsWithoutNewColumnsStillImport() throws {
        let t = try XCTUnwrap(CsvImporter.parse("date,amount,currency,merchant,category,source,message_id,description\n2026-12-01,10,AED,X,,,,\n").transactions.first)
        XCTAssertNil(t.kind)
        XCTAssertEqual(t.wallet, .bank)
        XCTAssertNil(t.account)
    }
}
