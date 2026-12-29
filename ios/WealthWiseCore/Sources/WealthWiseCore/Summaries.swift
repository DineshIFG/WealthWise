import Foundation

/// A stored transaction as the summary logic sees it.
public struct SpendItem: Hashable, Sendable {
    public let month: YearMonth
    public let category: String
    public let merchant: String
    public let amountMinor: Int64
    public let currency: String
    public let kind: TxKind
    public let wallet: Wallet
    public let purpose: Purpose

    public init(month: YearMonth, category: String, merchant: String, amountMinor: Int64,
                currency: String = "AED", kind: TxKind = .spend, wallet: Wallet = .bank, purpose: Purpose = .personal) {
        self.month = month
        self.category = category
        self.merchant = merchant
        self.amountMinor = amountMinor
        self.currency = currency
        self.kind = kind
        self.wallet = wallet
        self.purpose = purpose
    }
}

public struct NamedTotal: Hashable, Sendable {
    public let name: String
    public let minor: Int64
}

public struct MonthSummary: Hashable, Sendable {
    public let month: YearMonth
    /// Spending only (positive amounts), in the summary currency. Money moved to cash is not spending.
    public let totalMinor: Int64
    /// Income and refunds, as a positive number, plus what the business earned after its costs.
    public let incomeMinor: Int64
    public let byCategory: [NamedTotal]
    public let topMerchants: [NamedTotal]
    /// Money moved into the cash wallet this month (ATM withdrawals, cash added).
    public let cashInMinor: Int64
    /// Spending paid with cash this month (already part of `totalMinor`).
    public let cashSpentMinor: Int64
    /// Spending in other currencies, left out of the totals above (no exchange rates offline).
    public let otherCurrencies: [NamedTotal]
}

public enum Summaries {
    /// Summary of one month for the household. Business costs are not household spending: the business only
    /// adds its profit (or takes away its loss) as income. With `currency`, only transactions in that currency are totalled and
    /// spending in other currencies is listed in `otherCurrencies`.
    public static func month(_ items: [SpendItem], _ month: YearMonth, currency: String? = nil, topN: Int = 5) -> MonthSummary {
        let inMonthAll = items.filter { $0.month == month }
        let inMonth = currency.map { c in inMonthAll.filter { $0.currency == c } } ?? inMonthAll
        let personal = inMonth.filter { $0.purpose == .personal }
        let business = inMonth.filter { $0.purpose == .business && $0.kind == .spend }
        let profit: Int64 = -business.reduce(Int64(0)) { $0 + $1.amountMinor }
        let spend = personal.filter { $0.kind == .spend }
        let received: Int64 = -spend.filter { $0.amountMinor < 0 }.reduce(Int64(0)) { $0 + $1.amountMinor }
        let byCategory = sumBy(spend) { $0.category }.filter { $0.minor > 0 }
        let topMerchants = sumBy(spend.filter { $0.amountMinor > 0 }) { $0.merchant }
        let others: [NamedTotal] = currency.map { c in
            sumBy(inMonthAll.filter { $0.currency != c && $0.kind == .spend && $0.purpose == .personal && $0.amountMinor > 0 }) { $0.currency }
        } ?? []
        return MonthSummary(
            month: month,
            totalMinor: spend.filter { $0.amountMinor > 0 }.reduce(0) { $0 + $1.amountMinor },
            incomeMinor: profit + received,
            byCategory: byCategory,
            topMerchants: Array(topMerchants.prefix(topN)),
            cashInMinor: personal.filter { $0.kind == .cashIn }.reduce(0) { $0 + $1.amountMinor },
            cashSpentMinor: spend.filter { $0.wallet == .cash && $0.amountMinor > 0 }.reduce(0) { $0 + $1.amountMinor },
            otherCurrencies: others
        )
    }

    public static func budgets(_ items: [SpendItem], _ month: YearMonth, limits: [String: Int64], currency: String) -> [BudgetStatus] {
        var spent: [String: Int64] = [:]
        for i in items where i.month == month && i.kind == .spend && i.purpose == .personal && i.currency == currency {
            spent[i.category, default: 0] += i.amountMinor
        }
        return limits.map { cat, limit in
            BudgetStatus(category: cat, month: month, limit: Money(limit, currency), spent: Money(spent[cat] ?? 0, currency))
        }.sorted { ($0.fraction, $1.category) > ($1.fraction, $0.category) }
    }

    /// Groups and sums, largest first. Ties keep first-seen order like Kotlin's stable sort.
    static func sumBy(_ items: [SpendItem], _ key: (SpendItem) -> String) -> [NamedTotal] {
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

/// The cash wallet: money moved into cash (ATM withdrawals, cash added by hand) minus cash payments.
/// Cash refunds (negative cash spending) go back into the wallet.
/// The household and the business each have their own cash; cash taken home moves from one to the other.
public enum CashWallet {
    /// Cash in hand per currency, over all time.
    public static func balances(_ items: [SpendItem], purpose: Purpose = .personal) -> [String: Int64] {
        var out: [String: Int64] = [:]
        for i in items {
            if let d = delta(i, purpose) { out[i.currency, default: 0] += d }
        }
        return out
    }

    public static func balance(_ items: [SpendItem], currency: String, purpose: Purpose = .personal) -> Int64 {
        balances(items, purpose: purpose)[currency] ?? 0
    }

    /// True once the user has any cash activity (so the wallet card is worth showing).
    public static func hasActivity(_ items: [SpendItem]) -> Bool { items.contains { delta($0, .personal) != nil } }

    /// What an item does to that cash, or nil when it has nothing to do with it.
    private static func delta(_ i: SpendItem, _ purpose: Purpose) -> Int64? {
        if i.kind == .drawing {
            guard i.wallet == .cash else { return nil }
            return purpose == .personal ? i.amountMinor : -i.amountMinor
        }
        guard i.purpose == purpose else { return nil }
        if i.kind == .cashIn { return i.amountMinor }
        return i.wallet == .cash ? -i.amountMinor : nil
    }
}

/// How ATM withdrawals are treated.
public enum CashRules {
    public static let cashWithdrawal = "Cash withdrawal"
    public static let cashAddedMerchant = "Cash added"

    /// The kind to store. An explicit kind (from a backup file, or set by the user) wins.
    /// Otherwise a bank withdrawal (category "Cash withdrawal", positive amount) becomes `.cashIn`
    /// when `treatAtmAsCash` is on, and `.spend` when it is off.
    public static func resolveKind(_ explicit: TxKind?, category: String, amountMinor: Int64, wallet: Wallet, treatAtmAsCash: Bool) -> TxKind {
        if let explicit { return explicit }
        return treatAtmAsCash && isBankWithdrawal(category: category, amountMinor: amountMinor, wallet: wallet) ? .cashIn : .spend
    }

    public static func isBankWithdrawal(category: String, amountMinor: Int64, wallet: Wallet) -> Bool {
        category == cashWithdrawal && amountMinor > 0 && wallet == .bank
    }
}
