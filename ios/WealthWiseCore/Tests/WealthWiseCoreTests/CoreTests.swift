import XCTest
@testable import WealthWiseCore

final class AmountParserTests: XCTestCase {
    func testParsesCommonFormats() {
        XCTAssertEqual(AmountParser.toMinor("1,234.50"), 123_450)
        XCTAssertEqual(AmountParser.toMinor("LKR 2,450.00"), 245_000)
        XCTAssertEqual(AmountParser.toMinor("(12.00)"), -1200)
        XCTAssertEqual(AmountParser.toMinor("-12"), -1200)
        XCTAssertEqual(AmountParser.toMinor("0.005"), 1)
        XCTAssertNil(AmountParser.toMinor("abc"))
        XCTAssertNil(AmountParser.toMinor("1.2.3"))
    }
}

final class MoneyAndDateTests: XCTestCase {
    func testFormat() {
        XCTAssertEqual(Money(123_456_789, "AED").format(), "AED 1,234,567.89")
        XCTAssertEqual(Money(-5, "AED").format(), "-AED 0.05")
    }

    func testEpochDayRoundTrip() {
        let d = LocalDate(2026, 12, 8)
        XCTAssertEqual(LocalDate(epochDay: d.epochDay), d)
        XCTAssertEqual(LocalDate(1970, 1, 1).epochDay, 0)
        XCTAssertEqual(LocalDate(2026, 3, 31).minusMonths(1), LocalDate(2026, 2, 28))
        XCTAssertEqual(YearMonth(2026, 1).minusMonths(1), YearMonth(2025, 12))
    }
}

final class CsvImporterTests: XCTestCase {
    func testImportsExpectedHeader() {
        let csv = """
        date,amount,currency,merchant,category,source,message_id,description
        2026-12-01,"2,450.00",LKR,KEELLS SUPER,,HNB,abc123,"Card used at Keells, Colombo"
        2026-12-02,-500,LKR,Daraz,Shopping,Sampath,def456,Refund
        bad-date,10,LKR,X,,,,
        """
        let r = CsvImporter.parse(csv)
        XCTAssertEqual(r.transactions.count, 2)
        XCTAssertEqual(r.errors.count, 1)
        let t = r.transactions[0]
        XCTAssertEqual(t.date, LocalDate(2026, 12, 1))
        XCTAssertEqual(t.amount.minor, 245_000)
        XCTAssertEqual(t.externalId, "abc123")
        XCTAssertEqual(t.description, "Card used at Keells, Colombo")
        XCTAssertEqual(r.transactions[1].amount.minor, -50_000)
    }

    func testAcceptsAliasesAndOtherDateFormats() {
        let r = CsvImporter.parse("Transaction Date,Amt,Payee\r\n05/12/2026,99.99,Netflix\r\n")
        XCTAssertEqual(r.transactions.count, 1)
        XCTAssertEqual(r.transactions.first?.date, LocalDate(2026, 12, 5))
        XCTAssertEqual(r.transactions.first?.merchant, "Netflix")
        XCTAssertEqual(r.transactions.first?.amount.currency, "AED")
        XCTAssertEqual(CsvImporter.parseDate("1 Dec 2026"), LocalDate(2026, 12, 1))
        XCTAssertEqual(CsvImporter.parseDate("2026-12-01T10:00:00"), LocalDate(2026, 12, 1))
        XCTAssertNil(CsvImporter.parseDate("31/02/2026"))
    }

    func testRejectsMissingColumns() {
        XCTAssertFalse(CsvImporter.parse("merchant\nX\n").errors.isEmpty)
    }
}

final class EmailParserTests: XCTestCase {
    private func email(_ subject: String, _ body: String) -> EmailMessage {
        EmailMessage(id: "m1", from: "HNB Alerts <alerts@hnb.lk>", subject: subject, body: body, date: LocalDate(2026, 12, 4))
    }

    func testParsesCardAlert() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("Transaction Alert",
            "Your card ending 1234 was used for LKR 2,450.00 at KEELLS SUPER on 04/12/2026.")))
        XCTAssertEqual(t.amount.minor, 245_000)
        XCTAssertEqual(t.merchant, "Keells Super")
        XCTAssertEqual(t.externalId, "m1")
        XCTAssertEqual(t.sourceName, "HNB Alerts")
    }

    func testParsesRefundAsNegative() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("Refund processed", "Rs. 1,000.00 has been refunded to your account from DARAZ.")))
        XCTAssertEqual(t.amount.minor, -100_000)
        XCTAssertEqual(t.amount.currency, "LKR")
    }

    func testIgnoresOtp() {
        XCTAssertNil(EmailParsers.parse(email("Your OTP", "Use OTP 123456 for your purchase of LKR 500.00")))
    }

    func testIgnoresNonTransactions() {
        XCTAssertNil(EmailParsers.parse(email("Hello", "Meeting at 5pm")))
    }
}

final class CategorizerTests: XCTestCase {
    func testKeywordsAndUserRules() {
        XCTAssertEqual(Categorizer().categorize("Keells Super"), "Groceries")
        XCTAssertEqual(Categorizer().categorize("NETFLIX.COM"), "Subscriptions")
        XCTAssertEqual(Categorizer().categorize("Some Shop"), "Other")
        let rules = [MerchantNormalizer.key("Some Shop"): "Shopping"]
        XCTAssertEqual(Categorizer(userRules: rules).categorize("SOME SHOP"), "Shopping")
        XCTAssertEqual(MerchantNormalizer.clean("KEELLS SUPER - COLOMBO 03 PVT LTD"), "Keells Super - Colombo 03")
    }
}

final class SummariesTests: XCTestCase {
    private let dec = YearMonth(2026, 12)
    private lazy var items = [
        SpendItem(month: dec, category: "Groceries", merchant: "Keells", amountMinor: 50_000),
        SpendItem(month: dec, category: "Groceries", merchant: "Cargills", amountMinor: 30_000),
        SpendItem(month: dec, category: "Dining", merchant: "KFC", amountMinor: 20_000),
        SpendItem(month: YearMonth(2026, 11), category: "Dining", merchant: "KFC", amountMinor: 99_999),
    ]

    func testMonthSummary() {
        let s = Summaries.month(items, dec)
        XCTAssertEqual(s.totalMinor, 100_000)
        XCTAssertEqual(s.byCategory.first, NamedTotal(name: "Groceries", minor: 80_000))
        XCTAssertEqual(s.topMerchants.first?.name, "Keells")
    }

    func testBudgetLevels() {
        let b = Summaries.budgets(items, dec, limits: ["Groceries": 90_000, "Dining": 10_000], currency: "AED")
        XCTAssertEqual(b.first { $0.category == "Dining" }?.level, .over)
        XCTAssertEqual(b.first { $0.category == "Groceries" }?.level, .warning)
        XCTAssertEqual(b.first?.category, "Dining")
    }
}

final class CsvExporterTests: XCTestCase {
    func testRoundTripsThroughImporter() throws {
        let rows = [
            CsvExporter.Row(date: LocalDate(2026, 11, 2), amountMinor: 171_740, currency: "AED", merchant: "DirectRemit to Sri Lanka",
                            category: "Remittance to Sri Lanka", source: "Emirates NBD alert", messageId: "abc",
                            description: "Ref \"E6F\", 2801\nsecond line"),
            CsvExporter.Row(date: LocalDate(2026, 10, 3), amountMinor: -5, currency: "AED", merchant: "Salary",
                            category: "Income", source: nil, messageId: nil, description: nil),
        ]
        let r = CsvImporter.parse(CsvExporter.csv(rows))
        XCTAssertEqual(r.errors, [])
        XCTAssertEqual(r.transactions.count, 2)
        // Sorted oldest first.
        XCTAssertEqual(r.transactions[0].amount.minor, -5)
        XCTAssertNil(r.transactions[0].externalId)
        let t = r.transactions[1]
        XCTAssertEqual(t.date, LocalDate(2026, 11, 2))
        XCTAssertEqual(t.amount.minor, 171_740)
        XCTAssertEqual(t.category, "Remittance") // the old name, read from an old backup
        XCTAssertEqual(t.externalId, "abc")
        XCTAssertEqual(t.description, "Ref \"E6F\", 2801\nsecond line")
    }
}
