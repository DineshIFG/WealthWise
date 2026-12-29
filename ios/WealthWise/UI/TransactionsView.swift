import SwiftData
import SwiftUI
import WealthWiseCore

struct TransactionsView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query(sort: [SortDescriptor(\TxRecord.epochDay, order: .reverse), SortDescriptor(\TxRecord.createdAt, order: .reverse)])
    private var txs: [TxRecord]
    @Query(sort: [SortDescriptor(\CategoryRecord.sortOrder), SortDescriptor(\CategoryRecord.name)]) private var cats: [CategoryRecord]
    @State private var query = ""
    @State private var categoryFilter: String?
    @State private var sourceFilter: String?
    @State private var purposeFilter: Purpose?
    @State private var editing: TxRecord?
    @State private var adding = false

    var body: some View {
        let inMonth = txs.filter { $0.yearMonth == state.month.key }
        let shown = inMonth.filter { t in
            (categoryFilter == nil || t.category == categoryFilter) &&
                (purposeFilter == nil || t.txPurpose == purposeFilter) &&
                (sourceFilter == nil || sourceKey(t) == sourceFilter) &&
                (query.isEmpty || t.merchant.localizedCaseInsensitiveContains(query) || (t.details ?? "").localizedCaseInsensitiveContains(query))
        }
        let usedCats = Array(Set(inMonth.map(\.category))).sorted()
        // "Cash" plus each inbox, shown only when there is more than one source to pick from.
        let sources = Array(Set(inMonth.compactMap(sourceKey))).sorted()
        let spent = shown.filter { $0.txKind == .spend && $0.amountMinor > 0 && $0.currency == settings.currency }
            .reduce(Int64(0)) { $0 + $1.amountMinor }

        NavigationStack {
            List {
                MonthBar()
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        Chip(title: "All", selected: categoryFilter == nil) { categoryFilter = nil }
                        ForEach(usedCats, id: \.self) { c in
                            Chip(title: c, selected: categoryFilter == c) { categoryFilter = categoryFilter == c ? nil : c }
                        }
                    }
                }
                if settings.incomeType == .business || purposeFilter != nil {
                    HStack(spacing: 8) {
                        Chip(title: "Everything", selected: purposeFilter == nil) { purposeFilter = nil }
                        Chip(title: "Business", selected: purposeFilter == .business) { purposeFilter = .business }
                        Chip(title: "Personal", selected: purposeFilter == .personal) { purposeFilter = .personal }
                    }
                }
                if sources.count > 1 {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            Chip(title: "All sources", selected: sourceFilter == nil) { sourceFilter = nil }
                            ForEach(sources, id: \.self) { s in
                                Chip(title: s, selected: sourceFilter == s) { sourceFilter = sourceFilter == s ? nil : s }
                            }
                        }
                    }
                }
                Text("\(shown.count) transactions · \(money(spent, settings.currency)) spent").font(.caption).foregroundStyle(.secondary)
                ForEach(shown) { t in
                    Button { editing = t } label: { TransactionRow(t: t, categories: cats) }
                        .foregroundStyle(.primary)
                }
            }
            .searchable(text: $query, prompt: "Search merchant")
            .navigationTitle("Spending")
            .toolbar {
                Button { adding = true } label: { Image(systemName: "plus") }.accessibilityLabel("Add a payment")
            }
            .sheet(item: $editing) { t in EditTransactionSheet(t: t, cats: cats) }
            .sheet(isPresented: $adding) { AddPaymentSheet(cats: cats, initialPurpose: purposeFilter ?? .personal) }
        }
    }

    /// Filter key: "Cash" for cash activity, the inbox for synced rows, nil for other manual / CSV rows.
    private func sourceKey(_ t: TxRecord) -> String? {
        if t.txWallet == .cash { return "Cash" }
        if t.source == Source.gmail.rawValue { return t.accountEmail ?? "Gmail" }
        return nil
    }
}

struct Chip: View {
    let title: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title).font(.subheadline)
                .padding(.horizontal, 12).padding(.vertical, 6)
                .background(selected ? Palette.teal.opacity(0.2) : Color.gray.opacity(0.12), in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

private struct EditTransactionSheet: View {
    let t: TxRecord
    let cats: [CategoryRecord]
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var merchant = ""
    @State private var amount = ""
    @State private var category = ""
    @State private var applyAll = false
    @State private var cashIn = false
    @State private var paidCash = false
    @State private var purpose: Purpose = .personal
    @EnvironmentObject private var settings: AppSettings

    /// A bank withdrawal can be moved in or out of the cash wallet; anything else can be marked as paid with cash.
    private var isWithdrawal: Bool { t.txWallet == .bank && (t.isCashIn || t.category == CashRules.cashWithdrawal) }

    var body: some View {
        let minor = parseAmountField(amount)
        NavigationStack {
            Form {
                Section {
                    Text("\(t.date.shortTitle) · from \(t.accountEmail ?? t.sourceName ?? t.source.lowercased()) · \(t.currency)")
                        .font(.caption).foregroundStyle(.secondary)
                    if let d = t.details { Text(d).font(.caption).foregroundStyle(.secondary) }
                }
                Section {
                    TextField("Merchant", text: $merchant)
                    TextField("Amount (negative = income)", text: $amount).keyboardType(.numbersAndPunctuation)
                    CategoryPicker(title: "Category", selection: $category, categories: cats)
                    // Money taken home always comes out of the business.
                    if (settings.incomeType == .business || t.isBusiness) && t.txKind != .drawing { PurposePicker(selection: $purpose) }
                    if isWithdrawal {
                        Toggle("Move to cash wallet (not spending)", isOn: $cashIn)
                    } else if !t.isCashIn {
                        Toggle("Paid with cash", isOn: $paidCash)
                    }
                    Toggle("Always use this category for \(merchant)", isOn: $applyAll)
                }
                Section {
                    Button("Delete", role: .destructive) {
                        Store(context: context).delete(t)
                        dismiss()
                    }
                }
            }
            .navigationTitle("Edit transaction")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let kind: TxKind = isWithdrawal ? (cashIn ? .cashIn : .spend) : t.txKind
                        let wallet: Wallet = (isWithdrawal || t.isCashIn) ? t.txWallet : (paidCash ? .cash : .bank)
                        Store(context: context).update(t, merchant: merchant, amountMinor: minor!, category: category,
                                                       kind: kind, wallet: wallet, purpose: purpose, applyToMerchant: applyAll)
                        dismiss()
                    }
                    .disabled(minor == nil || merchant.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear {
                merchant = t.merchant
                amount = String(format: "%.2f", Double(t.amountMinor) / 100)
                category = t.category
                cashIn = t.isCashIn
                paidCash = t.txWallet == .cash
                purpose = t.txPurpose
            }
        }
    }
}

/// A payment entered by hand. Cash is the default: card and bank payments usually come from email.
struct AddPaymentSheet: View {
    let cats: [CategoryRecord]
    var initialPurpose: Purpose = .personal
    @State private var purpose: Purpose = .personal
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var wallet: Wallet = .cash
    @State private var merchant = ""
    @State private var amount = ""
    @State private var category = ""
    @State private var currency = ""
    @State private var date = Date()
    @State private var note = ""

    var body: some View {
        let minor = parseAmountField(amount)
        NavigationStack {
            Form {
                Section {
                    Picker("Paid with", selection: $wallet) {
                        Text("Cash").tag(Wallet.cash)
                        Text("Card / bank").tag(Wallet.bank)
                    }
                    .pickerStyle(.segmented)
                    if settings.incomeType == .business { PurposePicker(selection: $purpose) }
                    if wallet == .cash && !settings.treatAtmAsCash && purpose == .personal {
                        Text("ATM withdrawals are counted as spending right now, so this cash payment counts twice. Turn on \"ATM withdrawals go to the cash wallet\" in Settings.")
                            .font(.caption).foregroundStyle(Palette.danger)
                    }
                }
                Section {
                    TextField("Amount", text: $amount).keyboardType(.decimalPad)
                    TextField("Paid to / what for", text: $merchant)
                    CategoryPicker(title: "Category", selection: $category, categories: cats)
                    CurrencyPicker(title: "Currency", selection: $currency)
                    DatePicker("Date", selection: $date, in: ...Date(), displayedComponents: .date)
                    TextField("Note (optional)", text: $note)
                }
            }
            .navigationTitle(purpose == .business ? "Add a business cost" : "Add a payment")
            .onChange(of: purpose) { old, new in
                if category == defaultCategory(old) { category = defaultCategory(new) }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add") {
                        Store(context: context).addManual(date: LocalDate.from(date), amountMinor: minor!, merchant: merchant,
                                                          category: category, currency: currency, wallet: wallet, note: note, purpose: purpose)
                        // This payment may push its category to 80% / 100% of the budget.
                        Task { await BudgetNotifier.check(context: context, settings: settings) }
                        dismiss()
                    }
                    .disabled(minor == nil || minor == 0 || merchant.trimmingCharacters(in: .whitespaces).isEmpty || category.isEmpty)
                }
            }
            .onAppear {
                if category.isEmpty {
                    purpose = settings.incomeType == .business ? initialPurpose : .personal
                    category = defaultCategory(purpose)
                }
                if currency.isEmpty { currency = settings.currency }
            }
        }
    }
}

private extension AddPaymentSheet {
    func defaultCategory(_ purpose: Purpose) -> String {
        if purpose == .business { return Business.stock }
        return cats.first(where: { $0.name != CashRules.cashWithdrawal })?.name ?? Categorizer.other
    }
}

/// Cash that came in without an ATM email: starting cash in hand, cash received. Not income, not spending.
struct AddCashSheet: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var amount = ""
    @State private var currency = ""
    @State private var date = Date()
    @State private var note = ""

    var body: some View {
        let minor = parseAmountField(amount)
        NavigationStack {
            Form {
                Section {
                    TextField("Amount", text: $amount).keyboardType(.decimalPad)
                    CurrencyPicker(title: "Currency", selection: $currency)
                    DatePicker("Date", selection: $date, in: ...Date(), displayedComponents: .date)
                    TextField("Note, e.g. Cash in hand", text: $note)
                } footer: {
                    Text("For cash you already have, or cash received. ATM withdrawals from your synced emails are added automatically.")
                }
            }
            .navigationTitle("Add cash to wallet")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add") {
                        Store(context: context).addCash(date: LocalDate.from(date), amountMinor: minor!, currency: currency, note: note)
                        dismiss()
                    }
                    .disabled((minor ?? 0) <= 0)
                }
            }
            .onAppear { if currency.isEmpty { currency = settings.currency } }
        }
    }
}
