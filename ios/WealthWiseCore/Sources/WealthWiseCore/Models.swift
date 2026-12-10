import Foundation

/// Where a transaction came from.
public enum Source: String, Codable, Sendable {
    case gmail = "GMAIL", csv = "CSV", manual = "MANUAL"
}

/// What a transaction does to the user's money.
///
/// - `spend`: normal spending (positive) or income / refund (negative).
/// - `cashIn`: money moved into the cash wallet, e.g. an ATM withdrawal. It is not spending:
///   the cash payments made later from the wallet are the spending, so it is never counted twice.
/// - `transfer`: money moved between your own accounts, e.g. paying the credit card bill. It is listed but
///   not spending: the card purchases it pays for are already counted.
public enum TxKind: String, Codable, Sendable, CaseIterable {
    case spend = "SPEND", cashIn = "CASH_IN", transfer = "TRANSFER"

    public static func parse(_ raw: String?) -> TxKind? {
        guard let r = raw?.trimmingCharacters(in: .whitespaces).uppercased() else { return nil }
        return TxKind(rawValue: r)
    }
}

/// Which wallet paid: the bank (card / account, from email alerts) or cash in hand.
public enum Wallet: String, Codable, Sendable, CaseIterable {
    case bank = "BANK", cash = "CASH"

    public static func parse(_ raw: String?) -> Wallet? {
        guard let r = raw?.trimmingCharacters(in: .whitespaces).uppercased() else { return nil }
        return Wallet(rawValue: r)
    }
}

/// Currencies the user can pick in Settings. Amounts are stored with 2 decimals for all of them.
public enum Currencies {
    public struct Info: Hashable, Sendable, Identifiable {
        public let code: String
        public let name: String
        public let decimals: Int
        public var id: String { code }

        public init(_ code: String, _ name: String, _ decimals: Int = 2) {
            self.code = code
            self.name = name
            self.decimals = decimals
        }
    }

    public static let all: [Info] = [
        Info("AED", "UAE dirham"), Info("LKR", "Sri Lankan rupee"), Info("USD", "US dollar"), Info("EUR", "Euro"),
        Info("GBP", "British pound"), Info("INR", "Indian rupee"), Info("SAR", "Saudi riyal"), Info("QAR", "Qatari riyal"),
        Info("OMR", "Omani rial"), Info("KWD", "Kuwaiti dinar"), Info("BHD", "Bahraini dinar"), Info("PKR", "Pakistani rupee"),
        Info("BDT", "Bangladeshi taka"), Info("NPR", "Nepalese rupee"), Info("MVR", "Maldivian rufiyaa"),
        Info("PHP", "Philippine peso"), Info("SGD", "Singapore dollar"), Info("MYR", "Malaysian ringgit"),
        Info("THB", "Thai baht"), Info("CNY", "Chinese yuan"), Info("JPY", "Japanese yen", 0),
        Info("KRW", "South Korean won", 0), Info("AUD", "Australian dollar"), Info("NZD", "New Zealand dollar"),
        Info("CAD", "Canadian dollar"), Info("CHF", "Swiss franc"), Info("ZAR", "South African rand"),
        Info("EGP", "Egyptian pound"),
    ]

    public static func info(_ code: String) -> Info? { all.first { $0.code == code.uppercased() } }

    /// Decimals to show: 0 for currencies like JPY, otherwise 2. Unknown codes use 2.
    public static func decimals(_ code: String) -> Int { info(code)?.decimals ?? 2 }

    /// A 3-letter ISO code, or nil.
    public static func normalize(_ raw: String) -> String? {
        let c = raw.trimmingCharacters(in: .whitespaces).uppercased()
        return c.count == 3 && c.allSatisfy({ $0.isASCII && $0.isUppercase && $0.isLetter }) ? c : nil
    }
}

/// A calendar day with no time zone, like Java's LocalDate.
public struct LocalDate: Hashable, Comparable, Codable, Sendable, CustomStringConvertible {
    public let year: Int
    public let month: Int
    public let day: Int

    public init(_ year: Int, _ month: Int, _ day: Int) {
        self.year = year
        self.month = month
        self.day = day
    }

    /// Returns nil when the day does not exist (e.g. 31 Feb).
    public static func valid(_ year: Int, _ month: Int, _ day: Int) -> LocalDate? {
        guard (1...12).contains(month), day >= 1, year > 0 else { return nil }
        var c = DateComponents()
        c.year = year; c.month = month; c.day = 1
        guard let first = LocalDate.calendar.date(from: c),
              let range = LocalDate.calendar.range(of: .day, in: .month, for: first),
              range.contains(day) else { return nil }
        return LocalDate(year, month, day)
    }

    static let calendar: Calendar = {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        return cal
    }()

    /// Today in the device's time zone.
    public static func today() -> LocalDate { from(Date(), timeZone: .current) }

    public static func from(_ date: Date, timeZone: TimeZone = .current) -> LocalDate {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let c = cal.dateComponents([.year, .month, .day], from: date)
        return LocalDate(c.year!, c.month!, c.day!)
    }

    /// Days since 1970-01-01 (same as Java's toEpochDay).
    public var epochDay: Int {
        var c = DateComponents()
        c.year = year; c.month = month; c.day = day
        let d = LocalDate.calendar.date(from: c)!
        return Int((d.timeIntervalSince1970 / 86_400).rounded(.down))
    }

    public init(epochDay: Int) {
        let d = Date(timeIntervalSince1970: TimeInterval(epochDay) * 86_400)
        self = LocalDate.from(d, timeZone: TimeZone(identifier: "UTC")!)
    }

    public func plusDays(_ n: Int) -> LocalDate { LocalDate(epochDay: epochDay + n) }

    public func minusMonths(_ n: Int) -> LocalDate {
        let ym = yearMonth.minusMonths(n)
        return LocalDate(ym.year, ym.month, min(day, ym.lengthOfMonth))
    }

    public var yearMonth: YearMonth { YearMonth(year, month) }

    public static func < (a: LocalDate, b: LocalDate) -> Bool {
        (a.year, a.month, a.day) < (b.year, b.month, b.day)
    }

    /// ISO format, 2026-12-08.
    public var description: String { String(format: "%04d-%02d-%02d", year, month, day) }
}

public struct YearMonth: Hashable, Comparable, Codable, Sendable, CustomStringConvertible {
    public let year: Int
    public let month: Int

    public init(_ year: Int, _ month: Int) {
        self.year = year
        self.month = month
    }

    /// yyyyMM, e.g. 202612.
    public var key: Int { year * 100 + month }
    public init(key: Int) { self.init(key / 100, key % 100) }

    public static func now() -> YearMonth { LocalDate.today().yearMonth }

    public func plusMonths(_ n: Int) -> YearMonth {
        let total = year * 12 + (month - 1) + n
        return YearMonth(total / 12, total % 12 + 1)
    }

    public func minusMonths(_ n: Int) -> YearMonth { plusMonths(-n) }

    public var lengthOfMonth: Int {
        var c = DateComponents()
        c.year = year; c.month = month; c.day = 1
        let d = LocalDate.calendar.date(from: c)!
        return LocalDate.calendar.range(of: .day, in: .month, for: d)!.count
    }

    public static func < (a: YearMonth, b: YearMonth) -> Bool { a.key < b.key }

    public var description: String { String(format: "%04d-%02d", year, month) }
}

/// Money is kept in minor units (cents) to avoid floating point errors.
public struct Money: Hashable, Sendable {
    public let minor: Int64
    public let currency: String

    public init(_ minor: Int64, _ currency: String = "AED") {
        self.minor = minor
        self.currency = currency
    }

    public static func zero(_ currency: String = "AED") -> Money { Money(0, currency) }

    public static func + (a: Money, b: Money) -> Money { Money(a.minor + b.minor, a.currency) }

    /// "AED 1,234.50"
    public func format() -> String { Money.format(minor, currency) }

    /// "AED 1,234.50", "JPY 1,235", "-LKR 20.00". Shows the currency's usual number of decimals.
    public static func format(_ minor: Int64, _ currency: String) -> String {
        let sign = minor < 0 ? "-" : ""
        let abs = minor.magnitude
        if Currencies.decimals(currency) == 0 { return "\(sign)\(currency) \(grouped((abs + 50) / 100))" }
        return "\(sign)\(currency) \(grouped(abs / 100)).\(String(format: "%02d", Int(abs % 100)))"
    }

    private static func grouped(_ n: UInt64) -> String {
        let digits = Array(String(n))
        var out = ""
        for (i, ch) in digits.enumerated() {
            if i > 0 && (digits.count - i) % 3 == 0 { out.append(",") }
            out.append(ch)
        }
        return out
    }
}

/// A transaction as understood by the core logic, before it is stored.
/// Positive amounts are spending; negative amounts are refunds / credits.
public struct ParsedTransaction: Hashable, Sendable {
    public var date: LocalDate
    public var amount: Money
    public var merchant: String
    public var category: String?
    public var source: Source
    public var sourceName: String?
    public var externalId: String?
    public var description: String?
    /// nil lets the app decide (an ATM withdrawal becomes `.cashIn` when that setting is on).
    public var kind: TxKind?
    public var wallet: Wallet
    /// The connected email account the transaction was synced from.
    public var account: String?
    /// RFC 822 Message-ID, so the same alert sent to two connected inboxes is stored once.
    public var fingerprint: String?

    public init(
        date: LocalDate, amount: Money, merchant: String, category: String? = nil, source: Source,
        sourceName: String? = nil, externalId: String? = nil, description: String? = nil,
        kind: TxKind? = nil, wallet: Wallet = .bank, account: String? = nil, fingerprint: String? = nil
    ) {
        self.kind = kind
        self.wallet = wallet
        self.account = account
        self.fingerprint = fingerprint
        self.date = date
        self.amount = amount
        self.merchant = merchant
        self.category = category
        self.source = source
        self.sourceName = sourceName
        self.externalId = externalId
        self.description = description
    }
}

public struct BudgetStatus: Hashable, Sendable {
    public enum Level: Sendable { case ok, warning, over }

    public let category: String
    public let month: YearMonth
    public let limit: Money
    public let spent: Money

    public init(category: String, month: YearMonth, limit: Money, spent: Money) {
        self.category = category
        self.month = month
        self.limit = limit
        self.spent = spent
    }

    public var fraction: Double { limit.minor <= 0 ? 0 : Double(spent.minor) / Double(limit.minor) }

    public var level: Level {
        if fraction >= 1.0 { return .over }
        if fraction >= 0.8 { return .warning }
        return .ok
    }

    public var remaining: Money { Money(limit.minor - spent.minor, limit.currency) }
}
