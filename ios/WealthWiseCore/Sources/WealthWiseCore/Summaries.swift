import Foundation

/// A stored transaction as the summary logic sees it.
public struct SpendItem: Hashable, Sendable {
    public let month: YearMonth
    public let category: String
    public let merchant: String
    public let amountMinor: Int64

    public init(month: YearMonth, category: String, merchant: String, amountMinor: Int64) {
        self.month = month
        self.category = category
        self.merchant = merchant
        self.amountMinor = amountMinor
    }
}

public struct NamedTotal: Hashable, Sendable {
    public let name: String
    public let minor: Int64
}

public struct MonthSummary: Hashable, Sendable {
    public let month: YearMonth
    /// Spending only (positive amounts).
    public let totalMinor: Int64
    /// Income and refunds, as a positive number.
    public let incomeMinor: Int64
    public let byCategory: [NamedTotal]
    public let topMerchants: [NamedTotal]
}

public enum Summaries {
    /// Spending totals leave out `Categorizer.nonSpending` items such as credit card bill payments.
    public static func month(_ items: [SpendItem], _ month: YearMonth, topN: Int = 5) -> MonthSummary {
        let inMonth = items.filter { $0.month == month && Categorizer.countsAsSpending($0.category) }
        let byCategory = sumBy(inMonth) { $0.category }.filter { $0.minor > 0 }
        let topMerchants = sumBy(inMonth.filter { $0.amountMinor > 0 }) { $0.merchant }
        return MonthSummary(
            month: month,
            totalMinor: inMonth.filter { $0.amountMinor > 0 }.reduce(0) { $0 + $1.amountMinor },
            incomeMinor: -inMonth.filter { $0.amountMinor < 0 }.reduce(0) { $0 + $1.amountMinor },
            byCategory: byCategory,
            topMerchants: Array(topMerchants.prefix(topN))
        )
    }

    public static func budgets(_ items: [SpendItem], _ month: YearMonth, limits: [String: Int64], currency: String) -> [BudgetStatus] {
        var spent: [String: Int64] = [:]
        for i in items where i.month == month { spent[i.category, default: 0] += i.amountMinor }
        return limits.map { cat, limit in
            BudgetStatus(category: cat, month: month, limit: Money(limit, currency), spent: Money(spent[cat] ?? 0, currency))
        }.sorted { ($0.fraction, $1.category) > ($1.fraction, $0.category) }
    }

    /// Groups and sums, largest first. Ties keep first-seen order like Kotlin's stable sort.
    private static func sumBy(_ items: [SpendItem], _ key: (SpendItem) -> String) -> [NamedTotal] {
        var order: [String] = []
        var totals: [String: Int64] = [:]
        for i in items {
            let k = key(i)
            if totals[k] == nil { order.append(k) }
            totals[k, default: 0] += i.amountMinor
        }
        return order.enumerated()
            .map { (idx: $0.offset, total: NamedTotal(name: $0.element, minor: totals[$0.element]!)) }
            .sorted { $0.total.minor != $1.total.minor ? $0.total.minor > $1.total.minor : $0.idx < $1.idx }
            .map(\.total)
    }
}
