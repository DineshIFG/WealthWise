import Foundation
import SwiftData
import WealthWiseCore

/// All writes to the database go through here (the SwiftUI views read with @Query).
@MainActor
struct Store {
    let context: ModelContext

    struct ImportResult {
        var added = 0
        var duplicates = 0
        var errors: [String] = []
    }

    static let palette: [UInt32] = [
        0x0F766E, 0x2563EB, 0xDB2777, 0xF59E0B, 0x7C3AED, 0x16A34A,
        0xDC2626, 0x0891B2, 0xEA580C, 0x4F46E5, 0x65A30D, 0x9333EA, 0x64748B,
    ]

    func ensureSeeded() {
        let count = (try? context.fetchCount(FetchDescriptor<CategoryRecord>())) ?? 0
        guard count == 0 else { return }
        for (i, name) in Categorizer.defaultCategories.enumerated() {
            context.insert(CategoryRecord(name: name, colorHex: Store.palette[i % Store.palette.count], sortOrder: i))
        }
        try? context.save()
    }

    func importCsv(_ text: String, currency: String) -> ImportResult {
        let parsed = CsvImporter.parse(text, defaultCurrency: currency)
        var r = importParsed(parsed.transactions)
        r.errors = parsed.errors
        return r
    }

    func knownExternalIds() -> Set<String> {
        let all = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.externalId != nil }))) ?? []
        return Set(all.compactMap(\.externalId))
    }

    func importParsed(_ list: [ParsedTransaction]) -> ImportResult {
        let rules = merchantRules()
        let categorizer = Categorizer(userRules: rules)
        var known = knownExternalIds()
        var categories = Set(((try? context.fetch(FetchDescriptor<CategoryRecord>())) ?? []).map(\.name))
        var r = ImportResult()
        for p in list {
            if let id = p.externalId {
                if known.contains(id) { r.duplicates += 1; continue }
                known.insert(id)
            }
            // A user rule beats the category in the file / parser; the parser beats keyword guessing.
            let category = rules[MerchantNormalizer.key(p.merchant)] ?? p.category ?? categorizer.categorize(p.merchant, description: p.description)
            if !categories.contains(category) {
                categories.insert(category)
                insertCategory(category)
            }
            context.insert(TxRecord(
                date: p.date, amountMinor: p.amount.minor, currency: p.amount.currency, merchant: p.merchant,
                category: category, source: p.source, sourceName: p.sourceName, externalId: p.externalId, details: p.description))
            r.added += 1
        }
        try? context.save()
        return r
    }

    func addManual(date: LocalDate, amountMinor: Int64, merchant: String, category: String, currency: String) {
        context.insert(TxRecord(date: date, amountMinor: amountMinor, currency: currency,
                                merchant: merchant.trimmingCharacters(in: .whitespaces), category: category, source: .manual))
        try? context.save()
    }

    /// Saves edits. If `applyToMerchant`, all past and future transactions from this merchant get the same category.
    func update(_ t: TxRecord, merchant: String, amountMinor: Int64, category: String, applyToMerchant: Bool) {
        t.merchant = merchant.trimmingCharacters(in: .whitespaces)
        t.amountMinor = amountMinor
        t.category = category
        if applyToMerchant {
            let key = MerchantNormalizer.key(t.merchant)
            if let existing = try? context.fetch(FetchDescriptor<MerchantRule>(predicate: #Predicate { $0.merchantKey == key })).first {
                existing.category = category
            } else {
                context.insert(MerchantRule(merchantKey: key, category: category))
            }
            let name = t.merchant
            let same = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.merchant == name }))) ?? []
            for s in same { s.category = category }
        }
        try? context.save()
    }

    func delete(_ t: TxRecord) {
        context.delete(t)
        try? context.save()
    }

    func setBudget(category: String, limitMinor: Int64) {
        let existing = try? context.fetch(FetchDescriptor<BudgetRecord>(predicate: #Predicate { $0.category == category })).first
        if limitMinor <= 0 {
            if let existing { context.delete(existing) }
        } else if let existing {
            existing.limitMinor = limitMinor
        } else {
            context.insert(BudgetRecord(category: category, limitMinor: limitMinor))
        }
        try? context.save()
    }

    func addCategory(_ raw: String) {
        let name = raw.trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty else { return }
        let exists = ((try? context.fetchCount(FetchDescriptor<CategoryRecord>(predicate: #Predicate { $0.name == name }))) ?? 0) > 0
        if !exists { insertCategory(name) }
        try? context.save()
    }

    private func insertCategory(_ name: String) {
        var h: UInt32 = 0
        for b in name.utf8 { h = h &* 31 &+ UInt32(b) }
        context.insert(CategoryRecord(name: name, colorHex: Store.palette[Int(h % UInt32(Store.palette.count))], sortOrder: 100))
    }

    private func merchantRules() -> [String: String] {
        let all = (try? context.fetch(FetchDescriptor<MerchantRule>())) ?? []
        return Dictionary(all.map { ($0.merchantKey, $0.category) }, uniquingKeysWith: { _, b in b })
    }
}
