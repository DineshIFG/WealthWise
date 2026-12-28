import Foundation

// Mirrors Business.kt: change both.

/// How the user earns, chosen at setup. It decides how "left to spend" is worked out and what Home shows.
public enum IncomeType: String, CaseIterable, Sendable {
    case monthly = "MONTHLY", daily = "DAILY", business = "BUSINESS"

    public var label: String {
        switch self {
        case .monthly: return "Monthly salary"
        case .daily: return "Daily income"
        case .business: return "Small business"
        }
    }

    public var hint: String {
        switch self {
        case .monthly: return "One income a month"
        case .daily: return "A different amount each day, for example wages, driving or tips"
        case .business: return "A shop, food stall, salon or anything you sell"
        }
    }
}

public enum Business {
    public static let sales = "Sales"
    public static let stock = "Stock & supplies"
    public static let wages = "Wages"

    /// Added to the category list when the user turns on business mode.
    public static let categories = [sales, stock, wages]

    public static let drawingMerchant = "Taken home"
    public static let drawingCategory = "Transfers"
    public static let countMerchant = "Cash count difference"
}

/// The household's income on an average day of the last `days` days.
public struct AverageDay: Hashable, Sendable {
    public let perDayMinor: Int64
    public let days: Int

    public init(perDayMinor: Int64, days: Int) {
        self.perDayMinor = perDayMinor
        self.days = days
    }

    /// Personal income plus business profit over the last 30 days (or since the first one), today left out
    /// because it is not over. Days without income count too. Nil with less than a week to go on.
    public static func of(_ items: [DatedItem], today: LocalDate, currency: String) -> AverageDay? {
        let income = items.filter { d in
            let i = d.item
            return i.kind == .spend && i.currency == currency && (i.purpose == .business || i.amountMinor < 0)
        }
        guard let first = income.map(\.date).min() else { return nil }
        let start = max(first, today.plusDays(-30))
        let days = today.epochDay - start.epochDay
        guard days >= 7 else { return nil }
        let window = income.filter { $0.date >= start && $0.date < today }
        let net: Int64 = -window.reduce(Int64(0)) { $0 + $1.item.amountMinor }
        return AverageDay(perDayMinor: max(net / Int64(days), 0), days: days)
    }
}

/// Income, costs and profit of the business over some days. Money counts on the day it is received or paid.
public struct BusinessReport: Hashable, Sendable {
    public struct Day: Hashable, Sendable {
        public let date: LocalDate
        /// Profit of the day.
        public let minor: Int64
    }

    public let start: LocalDate
    public let end: LocalDate
    public let incomeMinor: Int64
    public let costMinor: Int64
    /// Money the owner took home. Not a cost.
    public let drawnMinor: Int64
    public let byDay: [Day]
    public let costsByCategory: [NamedTotal]
    /// Profit of the period before, or nil when nothing was recorded in it.
    public let previousProfitMinor: Int64?

    public var profitMinor: Int64 { incomeMinor - costMinor }
    public var isEmpty: Bool { incomeMinor == 0 && costMinor == 0 && drawnMinor == 0 }

    /// The day with the highest profit, or nil when no day made one.
    public var bestDay: Day? {
        guard let best = byDay.max(by: { $0.minor < $1.minor }), best.minor > 0 else { return nil }
        return best
    }

    public static func build(_ items: [DatedItem], start: LocalDate, end: LocalDate, currency: String,
                             previousStart: LocalDate? = nil) -> BusinessReport {
        let all = items.filter { $0.item.currency == currency }
        let money = all.filter { $0.item.purpose == .business && $0.item.kind == .spend }
        let now = money.filter { $0.date >= start && $0.date <= end }
        var before: [DatedItem] = []
        if let p = previousStart { before = money.filter { $0.date >= p && $0.date < start } }
        let drawings = all.filter { $0.item.kind == .drawing && $0.date >= start && $0.date <= end }

        var profitByDay: [Int: Int64] = [:]
        for d in now { profitByDay[d.date.epochDay, default: 0] -= d.item.amountMinor }
        var days: [Day] = []
        for n in start.epochDay...max(end.epochDay, start.epochDay) {
            days.append(Day(date: LocalDate(epochDay: n), minor: profitByDay[n] ?? 0))
        }
        let costs = now.map(\.item).filter { $0.amountMinor > 0 }
        let income = now.map(\.item).filter { $0.amountMinor < 0 }
        return BusinessReport(
            start: start,
            end: end,
            incomeMinor: -total(income),
            costMinor: total(costs),
            drawnMinor: total(drawings.map(\.item)),
            byDay: days,
            costsByCategory: Summaries.sumBy(costs) { $0.category },
            previousProfitMinor: before.isEmpty ? nil : -total(before.map(\.item))
        )
    }

    public static func week(_ items: [DatedItem], monday: LocalDate, currency: String) -> BusinessReport {
        build(items, start: monday, end: monday.plusDays(6), currency: currency, previousStart: monday.plusDays(-7))
    }

    public static func month(_ items: [DatedItem], _ month: YearMonth, currency: String) -> BusinessReport {
        build(items, start: month.atDay(1), end: month.lastDay, currency: currency, previousStart: month.minusMonths(1).atDay(1))
    }

    private static func total(_ items: [SpendItem]) -> Int64 { items.reduce(Int64(0)) { $0 + $1.amountMinor } }
}

/// What happened between the user and someone in the credit book.
public enum CreditAction: String, CaseIterable, Sendable {
    /// The user gave goods, work or a loan: they owe the user more.
    case gave
    case theyPaid
    /// The user got goods, work or a loan: the user owes them more.
    case took
    case iPaid

    public var label: String {
        switch self {
        case .gave: return "I gave"
        case .theyPaid: return "They paid me"
        case .took: return "I took"
        case .iPaid: return "I paid them"
        }
    }

    /// On the balance: positive = they owe the user.
    public func signed(_ amountMinor: Int64) -> Int64 { self == .gave || self == .iPaid ? amountMinor : -amountMinor }

    /// True when the entry adds to a debt, false when it pays one back.
    public var isNewDebt: Bool { self == .gave || self == .took }

    /// What the user most likely wants to add next.
    public static func suggested(_ balanceMinor: Int64) -> CreditAction {
        if balanceMinor > 0 { return .theyPaid }
        return balanceMinor < 0 ? .iPaid : .gave
    }
}

/// What a credit book entry does to the user's own money, so cash and profit stay right.
///
/// Goods given or taken on credit move no money. When they are paid it is income or a cost. Lent and borrowed
/// money moves cash without being either. The bank balance is not tracked, so a loan through the bank records nothing.
public enum CreditMoney {
    public struct Effect: Hashable, Sendable {
        public let kind: TxKind
        public let amountMinor: Int64
    }

    /// `loan` = money was lent, not goods or work. Nil `wallet` = the user chose not to record it.
    public static func effect(_ action: CreditAction, _ amountMinor: Int64, loan: Bool, wallet: Wallet?) -> Effect? {
        guard let wallet else { return nil }
        let moneyIn = action == .theyPaid || action == .took
        if loan {
            return wallet == .cash ? Effect(kind: .cashIn, amountMinor: moneyIn ? amountMinor : -amountMinor) : nil
        }
        if action.isNewDebt { return nil }
        return Effect(kind: .spend, amountMinor: moneyIn ? -amountMinor : amountMinor)
    }
}
