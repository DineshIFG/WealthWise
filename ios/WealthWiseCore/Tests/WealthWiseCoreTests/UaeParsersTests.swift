import XCTest
@testable import WealthWiseCore

final class UaeParsersTests: XCTestCase {
    private let day = LocalDate(2026, 11, 2)
    private func email(_ from: String, _ subject: String, _ body: String) -> EmailMessage {
        EmailMessage(id: "id1", from: from, subject: subject, body: body, date: day)
    }

    func testEnbdRemittance() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("Emirates NBD <alert@emiratesnbd.com>",
            "Emirates NBD Transaction advice for account ending with 2801",
            "AED 1717.40 has been deducted from your account 2801 for issuance of DirectRemit ref E6F57F9238D8.")))
        XCTAssertEqual(t.amount.minor, 171_740)
        XCTAssertEqual(t.category, Categorizer.remittance)
    }

    func testEnbdSalaryIsIncome() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("alert@emiratesnbd.com", "Emirates NBD Transaction advice",
            "Salary of AED 3,650.00 has been credited to your account 2801.")))
        XCTAssertEqual(t.amount.minor, -365_000)
        XCTAssertEqual(t.category, Categorizer.income)
    }

    func testEnbdCardBillPaymentSkipped() {
        XCTAssertNil(EmailParsers.parse(email("alert@emiratesnbd.com", "Emirates NBD Transaction advice",
            "AED 843.62 has been deducted from your account towards payment of your Credit Card ending 2753.")))
        XCTAssertNil(EmailParsers.parse(email("CardPayment@emiratesnbd.com", "Thank you for your Credit Card bill payment",
            "Payment of AED 843.62 towards your Credit Card ending 2753 on 02/11/2026")))
    }

    func testEnbdDuplicateTransferSkipped() {
        XCTAssertNil(EmailParsers.parse(email("OnlineBanking@emiratesnbd.com", "Local Bank Transfer", "Amount: AED 400.00")))
    }

    func testEnbdAtm() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("ATMBanking@emiratesnbd.com", "Cash Withdrawal",
            "Your transaction completed on *13th Nov 2026*\nAmount: AED 100.00\nMachine location: NASSEM AL MADINA SUPERMARKET\n")))
        XCTAssertEqual(t.amount.minor, 10_000)
        XCTAssertEqual(t.merchant, "ATM - Nassem Al Madina Supermarket")
        XCTAssertEqual(t.category, "Cash withdrawal")
    }

    func testEnbdDuPayment() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("OnlineBanking@emiratesnbd.com", "DU payment",
            "Payment for 0525883955\nDebit Amount: AED 20.00\nPaid from credit card 2753")))
        XCTAssertEqual(t.amount.minor, 2000)
        XCTAssertEqual(t.merchant, "du")
        XCTAssertEqual(t.category, "Mobile & internet")
    }

    func testDreamDubaiReceipt() throws {
        let t = try XCTUnwrap(EmailParsers.parse(email("Dream Dubai <support@dreamdubai.com>", "Order Confirmation",
            "Order 26990765\nPurchase Date: *30 November 2026, 9:12 PM*\nSubtotal AED92.00\nTotal AED92.00")))
        XCTAssertEqual(t.amount.minor, 9200)
        XCTAssertEqual(t.date, LocalDate(2026, 11, 30))
        XCTAssertEqual(t.category, "Raffles & draws")
    }

    func testRealCsvMatchesSummaryTotals() throws {
        let url = try XCTUnwrap(Bundle.module.url(forResource: "sample-transactions", withExtension: "csv"))
        let r = CsvImporter.parse(try String(contentsOf: url, encoding: .utf8))
        XCTAssertEqual(r.transactions.count, 19)
        XCTAssertEqual(r.errors, [])
        let items = r.transactions.map {
            SpendItem(month: $0.date.yearMonth, category: $0.category ?? "Other", merchant: $0.merchant, amountMinor: $0.amount.minor)
        }
        XCTAssertEqual(Summaries.month(items, YearMonth(2026, 10)).totalMinor, 316_908)
        XCTAssertEqual(Summaries.month(items, YearMonth(2026, 11)).totalMinor, 247_990)
        XCTAssertEqual(Summaries.month(items, YearMonth(2026, 11)).incomeMinor, 365_000)
    }
}
