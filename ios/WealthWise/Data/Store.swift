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

    func importCsv(_ text: String, currency: String, treatAtmAsCash: Bool) -> ImportResult {
        let parsed = CsvImporter.parse(text, defaultCurrency: currency)
        var r = importParsed(parsed.transactions, treatAtmAsCash: treatAtmAsCash)
        r.errors = parsed.errors
        return r
    }

    func knownExternalIds() -> Set<String> {
        let all = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.externalId != nil }))) ?? []
        return Set(all.compactMap(\.externalId))
    }

    func knownFingerprints() -> Set<String> {
        let all = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.fingerprint != nil }))) ?? []
        return Set(all.compactMap(\.fingerprint))
    }

    func importParsed(_ list: [ParsedTransaction], treatAtmAsCash: Bool) -> ImportResult {
        let rules = merchantRules()
        let purposes = merchantPurposes()
        let categorizer = Categorizer(userRules: rules)
        var known = knownExternalIds()
        // The same alert delivered to two connected inboxes has the same Message-ID.
        var fingerprints = knownFingerprints()
        var categories = Set(((try? context.fetch(FetchDescriptor<CategoryRecord>())) ?? []).map(\.name))
        var r = ImportResult()
        for p in list {
            if let id = p.externalId {
                if known.contains(id) { r.duplicates += 1; continue }
                known.insert(id)
            }
            if let fp = p.fingerprint {
                if fingerprints.contains(fp) { r.duplicates += 1; continue }
                fingerprints.insert(fp)
            }
            // A user rule beats the category in the file / parser; the parser beats keyword guessing.
            let category = rules[MerchantNormalizer.key(p.merchant)] ?? p.category ?? categorizer.categorize(p.merchant, description: p.description)
            if !categories.contains(category) {
                categories.insert(category)
                insertCategory(category)
            }
            let kind = CashRules.resolveKind(p.kind, category: category, amountMinor: p.amount.minor, wallet: p.wallet,
                                             treatAtmAsCash: treatAtmAsCash)
            context.insert(TxRecord(
                date: p.date, amountMinor: p.amount.minor, currency: p.amount.currency, merchant: p.merchant,
                category: category, source: p.source, sourceName: p.sourceName, externalId: p.externalId, details: p.description,
                kind: kind, wallet: p.wallet, accountEmail: p.account, fingerprint: p.fingerprint,
                purpose: p.purpose ?? purposes[MerchantNormalizer.key(p.merchant)] ?? .personal))
            r.added += 1
        }
        try? context.save()
        return r
    }

    /// A payment (or income, if negative) entered by hand, paid from `wallet`.
    @discardableResult
    func addManual(date: LocalDate, amountMinor: Int64, merchant: String, category: String, currency: String,
                   wallet: Wallet = .cash, note: String? = nil, purpose: Purpose = .personal, kind: TxKind = .spend) -> TxRecord {
        addCategory(category)
        let n = note?.trimmingCharacters(in: .whitespaces)
        let t = TxRecord(date: date, amountMinor: amountMinor, currency: currency,
                                merchant: merchant.trimmingCharacters(in: .whitespaces), category: category, source: .manual,
                                kind: kind, wallet: wallet, note: (n?.isEmpty ?? true) ? nil : n, purpose: purpose)
        context.insert(t)
        try? context.save()
        return t
    }

    /// Cash that came into the wallet without an ATM email (starting cash, cash received). Not income or spending.
    @discardableResult
    func addCash(date: LocalDate, amountMinor: Int64, currency: String, note: String?, purpose: Purpose = .personal) -> TxRecord {
        addCategory(CashRules.cashWithdrawal)
        let n = note?.trimmingCharacters(in: .whitespaces) ?? ""
        let t = TxRecord(date: date, amountMinor: amountMinor, currency: currency,
                                merchant: n.isEmpty ? CashRules.cashAddedMerchant : n, category: CashRules.cashWithdrawal,
                                source: .manual, kind: .cashIn, wallet: .cash, purpose: purpose)
        context.insert(t)
        try? context.save()
        return t
    }

    /// Applies the ATM setting to every bank withdrawal already stored.
    func applyAtmSetting(_ on: Bool) {
        let cat = CashRules.cashWithdrawal
        let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.category == cat }))) ?? []
        for t in rows where CashRules.isBankWithdrawal(category: t.category, amountMinor: t.amountMinor, wallet: t.txWallet) {
            t.kind = (on ? TxKind.cashIn : TxKind.spend).rawValue
        }
        try? context.save()
    }

    func count(inCurrency code: String) -> Int {
        (try? context.fetchCount(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.currency == code }))) ?? 0
    }

    /// Marks transactions in one currency as another (no conversion), for when the wrong currency was set.
    func relabelCurrency(from: String, to: String) {
        let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.currency == from }))) ?? []
        for t in rows { t.currency = to }
        for g in goals() where g.currency == from { g.currency = to }
        for b in bills() where b.currency == from { b.currency = to }
        for p in creditPeople() where p.currency == from { p.currency = to }
        try? context.save()
    }

    // MARK: Goals and bills

    func goals() -> [GoalRecord] { (try? context.fetch(FetchDescriptor<GoalRecord>())) ?? [] }

    func bills() -> [BillRecord] { (try? context.fetch(FetchDescriptor<BillRecord>())) ?? [] }

    func addGoal(name: String, targetMinor: Int64, currency: String, targetDate: LocalDate?) {
        context.insert(GoalRecord(name: name.trimmingCharacters(in: .whitespaces), targetMinor: targetMinor, currency: currency,
                                  targetEpochDay: targetDate?.epochDay))
        try? context.save()
    }

    /// Puts money into a goal; a negative amount takes it out.
    func addToGoal(_ g: GoalRecord, amountMinor: Int64) {
        context.insert(GoalEntryRecord(goalUid: g.uid, date: LocalDate.today(), amountMinor: amountMinor))
        try? context.save()
    }

    func deleteGoal(_ g: GoalRecord) {
        let id = g.uid
        let entries = (try? context.fetch(FetchDescriptor<GoalEntryRecord>())) ?? []
        for e in entries where e.goalUid == id { context.delete(e) }
        context.delete(g)
        try? context.save()
    }

    /// Moves the bill to its next due date. With `recordFrom`, the payment is also added as spending from that wallet.
    func payBill(_ b: BillRecord, recordFrom: Wallet?) {
        if let wallet = recordFrom {
            addManual(date: LocalDate.today(), amountMinor: b.amountMinor, merchant: b.name, category: b.category,
                      currency: b.currency, wallet: wallet, purpose: b.isBusiness ? .business : .personal)
        }
        b.nextDueEpochDay = b.plan.due(after: b.nextDue).epochDay
        try? context.save()
    }

    func deleteBill(_ b: BillRecord) {
        context.delete(b)
        try? context.save()
    }

    // MARK: Business

    func setIncomeType(_ type: IncomeType, settings: AppSettings) {
        settings.incomeType = type
        if type == .business { Business.categories.forEach(addCategory) }
    }

    /// `amountMinor` is positive; income is stored as a negative amount.
    func addIncome(date: LocalDate, amountMinor: Int64, from: String, currency: String, wallet: Wallet, purpose: Purpose) {
        let category = purpose == .business ? Business.sales : Categorizer.income
        let name = from.trimmingCharacters(in: .whitespaces)
        addManual(date: date, amountMinor: -amountMinor, merchant: name.isEmpty ? category : name, category: category,
                  currency: currency, wallet: wallet, purpose: purpose)
    }

    /// Money the owner takes out of the business for the household.
    func takeHome(amountMinor: Int64, currency: String, wallet: Wallet) {
        addManual(date: LocalDate.today(), amountMinor: amountMinor, merchant: Business.drawingMerchant,
                  category: Business.drawingCategory, currency: currency, wallet: wallet, purpose: .business, kind: .drawing)
    }

    /// Saves the business cash counted today. A difference is corrected with a cash transaction that is neither
    /// income nor a cost, so the next day starts from the real amount. Counting again replaces it.
    func closeDay(currency: String, countedMinor: Int64) {
        let today = LocalDate.today()
        let closes = (try? context.fetch(FetchDescriptor<DayCloseRecord>())) ?? []
        for c in closes where c.epochDay == today.epochDay {
            deleteLinked(c.linkId)
            context.delete(c)
        }
        try? context.save()
        let items = ((try? context.fetch(FetchDescriptor<TxRecord>())) ?? []).map(\.spendItem)
        let expected = CashWallet.balance(items, currency: currency, purpose: .business)
        var link: String?
        if countedMinor != expected {
            link = UUID().uuidString
            let t = addCash(date: today, amountMinor: countedMinor - expected, currency: currency, note: Business.countMerchant, purpose: .business)
            t.linkId = link
        }
        context.insert(DayCloseRecord(epochDay: today.epochDay, currency: currency, expectedMinor: expected, countedMinor: countedMinor, linkId: link))
        try? context.save()
    }

    // MARK: Credit book

    func creditPeople() -> [CreditPersonRecord] { (try? context.fetch(FetchDescriptor<CreditPersonRecord>())) ?? [] }

    func creditEntries() -> [CreditEntryRecord] { (try? context.fetch(FetchDescriptor<CreditEntryRecord>())) ?? [] }

    func addCreditPerson(name: String, currency: String) -> CreditPersonRecord {
        let p = CreditPersonRecord(name: name.trimmingCharacters(in: .whitespaces), currency: currency)
        context.insert(p)
        return p
    }

    /// Adds an entry and what it did to the user's money.
    func addCredit(_ person: CreditPersonRecord, action: CreditAction, date: LocalDate, amountMinor: Int64, loan: Bool,
                   wallet: Wallet?, note: String, purpose: Purpose) {
        var link: String?
        if let effect = CreditMoney.effect(action, amountMinor, loan: loan, wallet: wallet) {
            let t: TxRecord
            if effect.kind == .cashIn {
                t = addCash(date: date, amountMinor: effect.amountMinor, currency: person.currency, note: person.name, purpose: purpose)
            } else {
                let income = effect.amountMinor < 0
                let category: String
                if purpose == .business {
                    category = income ? Business.sales : Business.stock
                } else {
                    category = income ? Categorizer.income : Categorizer.other
                }
                t = addManual(date: date, amountMinor: effect.amountMinor, merchant: person.name, category: category,
                              currency: person.currency, wallet: wallet ?? .cash, note: note, purpose: purpose)
            }
            link = UUID().uuidString
            t.linkId = link
        }
        let n = note.trimmingCharacters(in: .whitespaces)
        context.insert(CreditEntryRecord(personUid: person.uid, date: date, amountMinor: action.signed(amountMinor), loan: loan,
                                         note: n.isEmpty ? nil : n, linkId: link))
        try? context.save()
    }

    func deleteCreditEntry(_ e: CreditEntryRecord) {
        deleteLinked(e.linkId)
        context.delete(e)
        try? context.save()
    }

    /// Removes the person from the book. Payments already recorded stay, because that money did move.
    func deleteCreditPerson(_ p: CreditPersonRecord) {
        let id = p.uid
        for e in creditEntries() where e.personUid == id { context.delete(e) }
        context.delete(p)
        try? context.save()
    }

    private func deleteLinked(_ linkId: String?) {
        guard let linkId else { return }
        let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.linkId == linkId }))) ?? []
        for t in rows { context.delete(t) }
    }

    // MARK: Email accounts

    func accounts() -> [EmailAccountRecord] {
        (try? context.fetch(FetchDescriptor<EmailAccountRecord>(sortBy: [SortDescriptor(\EmailAccountRecord.addedAt)]))) ?? []
    }

    func account(_ email: String) -> EmailAccountRecord? {
        try? context.fetch(FetchDescriptor<EmailAccountRecord>(predicate: #Predicate { $0.email == email })).first
    }

    @discardableResult
    func addAccount(_ email: String, lastSync: Date? = nil) -> EmailAccountRecord {
        if let a = account(email) { return a }
        let a = EmailAccountRecord(email: email, lastSync: lastSync)
        context.insert(a)
        try? context.save()
        return a
    }

    /// Synced rows from the single-account version get this inbox.
    func assignUnownedGmail(to email: String) {
        let gmail = Source.gmail.rawValue
        let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.source == gmail && $0.accountEmail == nil }))) ?? []
        for t in rows { t.accountEmail = email }
        try? context.save()
    }

    /// Removes an inbox. Its transactions stay unless `deleteTransactions`. Returns how many were deleted.
    @discardableResult
    func removeAccount(_ email: String, deleteTransactions: Bool) -> Int {
        if let a = account(email) { context.delete(a) }
        var deleted = 0
        if deleteTransactions {
            let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.accountEmail == email }))) ?? []
            deleted = rows.count
            for t in rows { context.delete(t) }
        }
        try? context.save()
        return deleted
    }

    /// One-time fix-ups for data from older versions. SwiftData adds the new columns by itself.
    func runMigrations(settings: AppSettings) {
        if settings.dataVersion < 2 {
            // Version 2: existing ATM withdrawals move to the cash wallet (the new default).
            applyAtmSetting(settings.treatAtmAsCash)
            settings.dataVersion = 2
        }
        if settings.dataVersion < 3 {
            // Version 3: the app is for every country, so "Remittance to Sri Lanka" becomes "Remittance".
            renameCategory(from: Categorizer.legacyRemittance, to: Categorizer.remittance)
            settings.dataVersion = 3
        }
    }

    private func renameCategory(from old: String, to new: String) {
        let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.category == old }))) ?? []
        for t in rows { t.category = new }
        let rules = (try? context.fetch(FetchDescriptor<MerchantRule>(predicate: #Predicate { $0.category == old }))) ?? []
        for r in rules { r.category = new }
        // Category names are unique: if the new name already exists, the old row goes instead.
        let budgets = (try? context.fetch(FetchDescriptor<BudgetRecord>())) ?? []
        if let b = budgets.first(where: { $0.category == old }) {
            if budgets.contains(where: { $0.category == new }) { context.delete(b) } else { b.category = new }
        }
        let categories = (try? context.fetch(FetchDescriptor<CategoryRecord>())) ?? []
        if let c = categories.first(where: { $0.name == old }) {
            if categories.contains(where: { $0.name == new }) { context.delete(c) } else { c.name = new }
        }
        try? context.save()
    }

    /// Saves edits. If `applyToMerchant`, all past and future transactions from this merchant get the same category.
    func update(_ t: TxRecord, merchant: String, amountMinor: Int64, category: String, kind: TxKind, wallet: Wallet,
                purpose: Purpose, applyToMerchant: Bool) {
        t.merchant = merchant.trimmingCharacters(in: .whitespaces)
        t.amountMinor = amountMinor
        t.category = category
        t.kind = kind.rawValue
        t.wallet = wallet.rawValue
        t.purpose = purpose.rawValue
        if applyToMerchant {
            let key = MerchantNormalizer.key(t.merchant)
            if let existing = try? context.fetch(FetchDescriptor<MerchantRule>(predicate: #Predicate { $0.merchantKey == key })).first {
                existing.category = category
                existing.purpose = purpose.rawValue
            } else {
                context.insert(MerchantRule(merchantKey: key, category: category, purpose: purpose.rawValue))
            }
            let name = t.merchant
            let same = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.merchant == name }))) ?? []
            for s in same {
                s.category = category
                if s.txKind == .spend { s.purpose = purpose.rawValue }
            }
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

    private func merchantPurposes() -> [String: Purpose] {
        var out: [String: Purpose] = [:]
        for r in (try? context.fetch(FetchDescriptor<MerchantRule>())) ?? [] {
            if let p = Purpose.parse(r.purpose) { out[r.merchantKey] = p }
        }
        return out
    }

    private func merchantRules() -> [String: String] {
        let all = (try? context.fetch(FetchDescriptor<MerchantRule>())) ?? []
        return Dictionary(all.map { ($0.merchantKey, $0.category) }, uniquingKeysWith: { _, b in b })
    }
}
