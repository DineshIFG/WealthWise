import Foundation
import SwiftData
import WealthWiseCore

@Model
final class TxRecord {
    var epochDay: Int
    /// yyyyMM, e.g. 202612, for fast month filters.
    var yearMonth: Int
    /// Minor units. Positive = spending, negative = income / refund.
    var amountMinor: Int64
    var currency: String
    var merchant: String
    var category: String
    /// GMAIL, CSV or MANUAL.
    var source: String
    var sourceName: String?
    /// Gmail message id, so the same email is never counted twice.
    var externalId: String?
    var details: String?
    var note: String?
    var createdAt: Date
    // Added with the cash wallet and multiple inboxes. Default values let SwiftData migrate old stores
    // automatically; AppMigrations then fixes up existing ATM withdrawals.
    /// SPEND or CASH_IN (money moved into the cash wallet, e.g. an ATM withdrawal).
    var kind: String = "SPEND"
    /// BANK or CASH: which wallet paid.
    var wallet: String = "BANK"
    /// The connected inbox this was synced from; nil for manual / CSV rows.
    var accountEmail: String? = nil
    /// RFC 822 Message-ID, to skip the same alert arriving in two connected inboxes.
    var fingerprint: String? = nil

    init(date: LocalDate, amountMinor: Int64, currency: String, merchant: String, category: String,
         source: Source, sourceName: String? = nil, externalId: String? = nil, details: String? = nil,
         kind: TxKind = .spend, wallet: Wallet = .bank, accountEmail: String? = nil, fingerprint: String? = nil, note: String? = nil) {
        epochDay = date.epochDay
        yearMonth = date.yearMonth.key
        self.amountMinor = amountMinor
        self.currency = currency
        self.merchant = merchant
        self.category = category
        self.source = source.rawValue
        self.sourceName = sourceName
        self.externalId = externalId
        self.details = details
        self.note = note
        createdAt = Date()
        self.kind = kind.rawValue
        self.wallet = wallet.rawValue
        self.accountEmail = accountEmail
        self.fingerprint = fingerprint
    }

    var txKind: TxKind { TxKind(rawValue: kind) ?? .spend }
    var txWallet: Wallet { Wallet(rawValue: wallet) ?? .bank }
    var isCashIn: Bool { txKind == .cashIn }
    var paidWithCash: Bool { txWallet == .cash && txKind == .spend }

    var date: LocalDate { LocalDate(epochDay: epochDay) }
    var month: YearMonth { YearMonth(key: yearMonth) }

    func setDate(_ d: LocalDate) {
        epochDay = d.epochDay
        yearMonth = d.yearMonth.key
    }
}

@Model
final class CategoryRecord {
    @Attribute(.unique) var name: String
    var colorHex: UInt32
    var sortOrder: Int

    init(name: String, colorHex: UInt32, sortOrder: Int) {
        self.name = name
        self.colorHex = colorHex
        self.sortOrder = sortOrder
    }
}

/// A monthly limit for a category. The same limit applies every month.
@Model
final class BudgetRecord {
    @Attribute(.unique) var category: String
    var limitMinor: Int64

    init(category: String, limitMinor: Int64) {
        self.category = category
        self.limitMinor = limitMinor
    }
}

/// "Transactions from this merchant go in this category."
@Model
final class MerchantRule {
    @Attribute(.unique) var merchantKey: String
    var category: String

    init(merchantKey: String, category: String) {
        self.merchantKey = merchantKey
        self.category = category
    }
}

/// A connected Gmail inbox. Each bank may send its alerts to a different one.
/// The refresh token is in the Keychain under `GmailAuth.refreshKey(for:)`.
@Model
final class EmailAccountRecord {
    @Attribute(.unique) var email: String
    var addedAt: Date
    var lastSync: Date?
    /// True when Google needs the user to sign in to this account again.
    var needsSignIn: Bool

    init(email: String, lastSync: Date? = nil) {
        self.email = email
        addedAt = Date()
        self.lastSync = lastSync
        needsSignIn = false
    }
}

/// Something the user saves for. The money saved is the sum of its GoalEntryRecord rows.
@Model
final class GoalRecord {
    var uid: UUID
    var name: String
    var targetMinor: Int64
    var currency: String
    var targetEpochDay: Int?
    var createdAt: Date

    init(name: String, targetMinor: Int64, currency: String, targetEpochDay: Int?) {
        uid = UUID()
        self.name = name
        self.targetMinor = targetMinor
        self.currency = currency
        self.targetEpochDay = targetEpochDay
        createdAt = Date()
    }

    func plan(_ entries: [GoalEntryRecord]) -> GoalPlan {
        let mine = entries.filter { $0.goalUid == uid }
        return GoalPlan(targetMinor: targetMinor, targetDate: targetEpochDay.map { LocalDate(epochDay: $0) },
                        entries: mine.map { GoalDeposit(LocalDate(epochDay: $0.epochDay), $0.amountMinor) })
    }
}

/// Money put into a goal, or taken out of it (negative). Not spending.
@Model
final class GoalEntryRecord {
    var goalUid: UUID
    var epochDay: Int
    var amountMinor: Int64

    init(goalUid: UUID, date: LocalDate, amountMinor: Int64) {
        self.goalUid = goalUid
        epochDay = date.epochDay
        self.amountMinor = amountMinor
    }
}

/// A bill or subscription that comes back every week, month or year.
@Model
final class BillRecord {
    var uid: UUID
    var name: String
    var amountMinor: Int64
    var currency: String
    var category: String
    /// A BillFrequency raw value.
    var frequency: String
    var nextDueEpochDay: Int
    /// Day of the month the user chose, kept so the 31st survives shorter months.
    var anchorDay: Int

    init(name: String, amountMinor: Int64, currency: String, category: String, frequency: BillFrequency, nextDue: LocalDate) {
        uid = UUID()
        self.name = name
        self.amountMinor = amountMinor
        self.currency = currency
        self.category = category
        self.frequency = frequency.rawValue
        nextDueEpochDay = nextDue.epochDay
        anchorDay = nextDue.day
    }

    var nextDue: LocalDate { LocalDate(epochDay: nextDueEpochDay) }
    var billFrequency: BillFrequency { BillFrequency(rawValue: frequency) ?? .monthly }
    var plan: BillPlan { BillPlan(amountMinor: amountMinor, nextDue: nextDue, frequency: billFrequency, anchorDay: anchorDay) }
}

extension TxRecord {
    var datedItem: DatedItem { DatedItem(date, spendItem) }

    var spendItem: SpendItem {
        SpendItem(month: month, category: category, merchant: merchant, amountMinor: amountMinor,
                  currency: currency, kind: txKind, wallet: txWallet)
    }
}
