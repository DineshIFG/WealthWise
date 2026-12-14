import Foundation

/// When to tell the user that a category's monthly budget is nearly used up or exceeded.
///
/// The app checks after each Gmail sync and after each payment added by hand. Each threshold fires
/// at most once per category per month: the keys of alerts already shown are kept by the app and
/// passed back in as `sent`. Mirrors core/src/main/kotlin/app/wealthwise/core/BudgetAlerts.kt: change both.
public enum BudgetAlerts {
    public enum Threshold: Int, CaseIterable, Sendable {
        case near = 80
        case over = 100

        public var percent: Int64 { Int64(rawValue) }
    }

    public struct Alert: Hashable, Sendable {
        public let category: String
        public let month: YearMonth
        public let threshold: Threshold
        public let spent: Money
        public let limit: Money

        /// Whole percent of the limit used, rounded down.
        public var percentUsed: Int64 { limit.minor <= 0 ? 0 : spent.minor * 100 / limit.minor }

        public var title: String {
            switch threshold {
            case .near: return "\(category) budget at \(percentUsed)%"
            case .over: return "\(category) budget exceeded"
            }
        }

        /// Only the category's own totals: no merchants, emails or account names.
        public var body: String {
            switch threshold {
            case .near:
                return "\(spent.format()) of \(limit.format()) spent this month. \(Money.format(limit.minor - spent.minor, limit.currency)) left."
            case .over:
                return "\(spent.format()) spent of \(limit.format()) this month. Over by \(Money.format(spent.minor - limit.minor, limit.currency))."
            }
        }
    }

    /// What to show now, and the keys to add to the sent set (including thresholds skipped over).
    public struct Check: Sendable {
        public let alerts: [Alert]
        public let newKeys: Set<String>
    }

    /// Lock-screen style text, which says nothing about amounts or categories.
    public static let publicTitle = "Budget alert"
    public static let publicBody = "Open WealthWise to see your budgets."

    public static func key(_ month: YearMonth, _ category: String, _ threshold: Threshold) -> String {
        "\(month)|\(threshold.rawValue)|\(category)"
    }

    /// True when `spentMinor` is at least `threshold` percent of `limitMinor` (exact integer maths).
    public static func reached(_ spentMinor: Int64, _ limitMinor: Int64, _ threshold: Threshold) -> Bool {
        limitMinor > 0 && spentMinor * 100 >= limitMinor * threshold.percent
    }

    /// The alerts due for `statuses` (one month, the app currency). Per category only the highest
    /// threshold reached is shown: jumping from 50% to 120% gives one "exceeded" alert, not two.
    /// Categories without a limit and thresholds already in `sent` are skipped.
    public static func check(_ statuses: [BudgetStatus], sent: Set<String>) -> Check {
        var alerts: [Alert] = []
        var keys = Set<String>()
        for s in statuses {
            let reachedNow = Threshold.allCases.filter { reached(s.spent.minor, s.limit.minor, $0) }
            guard let top = reachedNow.last else { continue }
            let unsent = reachedNow.map { key(s.month, s.category, $0) }.filter { !sent.contains($0) }
            if unsent.isEmpty { continue }
            keys.formUnion(unsent)
            if !sent.contains(key(s.month, s.category, top)) {
                alerts.append(Alert(category: s.category, month: s.month, threshold: top, spent: s.spent, limit: s.limit))
            }
        }
        return Check(alerts: alerts, newKeys: keys)
    }

    /// Keeps only the keys of `month`, so the stored set does not grow forever.
    public static func keepMonth(_ sent: Set<String>, _ month: YearMonth) -> Set<String> {
        sent.filter { $0.hasPrefix("\(month)|") }
    }
}
