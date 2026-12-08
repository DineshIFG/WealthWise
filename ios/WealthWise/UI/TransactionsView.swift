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
    @State private var editing: TxRecord?
    @State private var adding = false

    var body: some View {
        let inMonth = txs.filter { $0.yearMonth == state.month.key }
        let shown = inMonth.filter { t in
            (categoryFilter == nil || t.category == categoryFilter) &&
                (query.isEmpty || t.merchant.localizedCaseInsensitiveContains(query) || (t.details ?? "").localizedCaseInsensitiveContains(query))
        }
        let usedCats = Array(Set(inMonth.map(\.category))).sorted()
        let spent = shown.filter { $0.amountMinor > 0 && Categorizer.countsAsSpending($0.category) }.reduce(Int64(0)) { $0 + $1.amountMinor }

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
                Text("\(shown.count) transactions · \(money(spent, settings.currency)) spent").font(.caption).foregroundStyle(.secondary)
                ForEach(shown) { t in
                    Button { editing = t } label: { TransactionRow(t: t, categories: cats) }
                        .foregroundStyle(.primary)
                }
            }
            .searchable(text: $query, prompt: "Search merchant")
            .navigationTitle("Spending")
            .toolbar {
                Button { adding = true } label: { Image(systemName: "plus") }.accessibilityLabel("Add transaction")
            }
            .sheet(item: $editing) { t in EditTransactionSheet(t: t, cats: cats) }
            .sheet(isPresented: $adding) { AddTransactionSheet(cats: cats) }
        }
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

    var body: some View {
        let minor = parseAmountField(amount)
        NavigationStack {
            Form {
                Section {
                    Text("\(t.date.shortTitle) · from \(t.sourceName ?? t.source.lowercased())").font(.caption).foregroundStyle(.secondary)
                    if let d = t.details { Text(d).font(.caption).foregroundStyle(.secondary) }
                }
                Section {
                    TextField("Merchant", text: $merchant)
                    TextField("Amount (negative = income)", text: $amount).keyboardType(.numbersAndPunctuation)
                    CategoryPicker(title: "Category", selection: $category, categories: cats)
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
                        Store(context: context).update(t, merchant: merchant, amountMinor: minor!, category: category, applyToMerchant: applyAll)
                        dismiss()
                    }
                    .disabled(minor == nil || merchant.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear {
                merchant = t.merchant
                amount = String(format: "%.2f", Double(t.amountMinor) / 100)
                category = t.category
            }
        }
    }
}

private struct AddTransactionSheet: View {
    let cats: [CategoryRecord]
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var merchant = ""
    @State private var amount = ""
    @State private var category = ""
    @State private var date = Date()

    var body: some View {
        let minor = parseAmountField(amount)
        NavigationStack {
            Form {
                TextField("Merchant", text: $merchant)
                TextField("Amount (\(settings.currency))", text: $amount).keyboardType(.decimalPad)
                CategoryPicker(title: "Category", selection: $category, categories: cats)
                DatePicker("Date", selection: $date, in: ...Date(), displayedComponents: .date)
            }
            .navigationTitle("Add spending")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add") {
                        Store(context: context).addManual(date: LocalDate.from(date), amountMinor: minor!, merchant: merchant,
                                                          category: category, currency: settings.currency)
                        dismiss()
                    }
                    .disabled(minor == nil || merchant.trimmingCharacters(in: .whitespaces).isEmpty || category.isEmpty)
                }
            }
            .onAppear { if category.isEmpty { category = cats.first?.name ?? Categorizer.other } }
        }
    }
}
