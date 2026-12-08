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

    init(date: LocalDate, amountMinor: Int64, currency: String, merchant: String, category: String,
         source: Source, sourceName: String? = nil, externalId: String? = nil, details: String? = nil) {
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
        note = nil
        createdAt = Date()
    }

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

extension TxRecord {
    var spendItem: SpendItem { SpendItem(month: month, category: category, merchant: merchant, amountMinor: amountMinor) }
}
