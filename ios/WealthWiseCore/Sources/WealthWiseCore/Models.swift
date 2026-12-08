import Foundation

/// Where a transaction came from.
public enum Source: String, Codable, Sendable {
    case gmail = "GMAIL", csv = "CSV", manual = "MANUAL"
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

    public static func format(_ minor: Int64, _ currency: String) -> String {
        let sign = minor < 0 ? "-" : ""
        let abs = minor.magnitude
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

    public init(
        date: LocalDate, amount: Money, merchant: String, category: String? = nil, source: Source,
        sourceName: String? = nil, externalId: String? = nil, description: String? = nil
    ) {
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
