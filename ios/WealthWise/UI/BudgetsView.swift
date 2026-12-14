import SwiftData
import SwiftUI
import UserNotifications
import WealthWiseCore

struct BudgetsView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query private var txs: [TxRecord]
    @Query(sort: [SortDescriptor(\CategoryRecord.sortOrder), SortDescriptor(\CategoryRecord.name)]) private var cats: [CategoryRecord]
    @Query private var budgetRecords: [BudgetRecord]
    @State private var editing: BudgetEdit?
    @State private var notificationStatus: UNAuthorizationStatus = .notDetermined
    @Environment(\.scenePhase) private var scenePhase

    struct BudgetEdit: Identifiable {
        let category: String // empty = new budget
        let limit: Int64
        var id: String { category.isEmpty ? "__new" : category }
    }

    var body: some View {
        let cur = settings.currency
        let budgets = Summaries.budgets(txs.map(\.spendItem), state.month,
                                        limits: Dictionary(budgetRecords.map { ($0.category, $0.limitMinor) }, uniquingKeysWith: { a, _ in a }),
                                        currency: cur)
        NavigationStack {
            List {
                MonthBar()
                if budgets.isEmpty {
                    Text("No budgets yet. Tap + to set a monthly limit for a category, for example Raffles & draws.")
                        .foregroundStyle(.secondary)
                } else {
                    let limit = budgets.reduce(Int64(0)) { $0 + $1.limit.minor }
                    let spent = budgets.reduce(Int64(0)) { $0 + $1.spent.minor }
                    Text("Budgeted \(money(limit, cur)) · spent \(money(spent, cur))").font(.subheadline)
                }
                if !budgets.isEmpty && settings.budgetAlerts && notificationStatus == .denied {
                    HStack {
                        Text("Notifications are off for WealthWise. Turn them on to get an alert at 80% and 100% of a budget.")
                            .font(.footnote)
                        Spacer()
                        Button("Settings") {
                            if let url = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(url) }
                        }
                        .buttonStyle(.bordered)
                    }
                }
                ForEach(budgets, id: \.category) { b in
                    Button { editing = BudgetEdit(category: b.category, limit: b.limit.minor) } label: { BudgetRow(b: b, cur: cur) }
                        .foregroundStyle(.primary)
                }
            }
            .navigationTitle("Budgets")
            .task(id: scenePhase) { notificationStatus = await BudgetNotifier.status() }
            .toolbar {
                Button { editing = BudgetEdit(category: "", limit: 0) } label: { Image(systemName: "plus") }.accessibilityLabel("Add budget")
            }
            .sheet(item: $editing) { e in
                BudgetSheet(edit: e, cats: cats.filter { $0.name != Categorizer.income },
                            taken: Set(budgetRecords.map(\.category)), currency: cur)
            }
        }
    }
}

private struct BudgetRow: View {
    let b: BudgetStatus
    let cur: String

    var body: some View {
        let color: Color = switch b.level {
        case .ok: Palette.teal
        case .warning: Palette.warning
        case .over: Palette.danger
        }
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(b.category).fontWeight(.semibold)
                Spacer()
                Text("\(money(b.spent.minor, cur)) / \(money(b.limit.minor, cur))").font(.caption)
            }
            ProgressView(value: min(max(b.fraction, 0), 1)).tint(color)
            Text(b.level == .over ? "Over by \(money(-b.remaining.minor, cur))" : "\(money(b.remaining.minor, cur)) left")
                .font(.caption).foregroundStyle(color)
        }
        .padding(.vertical, 4)
    }
}

private struct BudgetSheet: View {
    let edit: BudgetsView.BudgetEdit
    let cats: [CategoryRecord]
    let taken: Set<String>
    let currency: String
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var category = ""
    @State private var amount = ""

    var body: some View {
        let minor = parseAmountField(amount)
        NavigationStack {
            Form {
                if edit.category.isEmpty {
                    CategoryPicker(title: "Category", selection: $category, categories: cats)
                } else {
                    Text(edit.category).font(.headline)
                }
                TextField("Monthly limit (\(currency))", text: $amount).keyboardType(.decimalPad)
                Text("The same limit applies every month.").font(.caption).foregroundStyle(.secondary)
                if !edit.category.isEmpty {
                    Button("Remove budget", role: .destructive) {
                        Store(context: context).setBudget(category: edit.category, limitMinor: 0)
                        dismiss()
                    }
                }
            }
            .navigationTitle(edit.category.isEmpty ? "New monthly budget" : "Edit budget")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        Store(context: context).setBudget(category: category, limitMinor: minor!)
                        let settings = AppSettings.shared
                        Task {
                            // The user sees the bar right away: thresholds already reached are marked, not notified.
                            await BudgetNotifier.check(context: context, settings: settings, silent: true)
                            // First budget with alerts on: iOS asks once whether WealthWise may notify.
                            if settings.budgetAlerts { await BudgetNotifier.requestPermission() }
                        }
                        dismiss()
                    }
                    .disabled(minor == nil || minor! <= 0 || category.isEmpty)
                }
            }
            .onAppear {
                if edit.category.isEmpty {
                    category = cats.first { !taken.contains($0.name) }?.name ?? Categorizer.other
                } else {
                    category = edit.category
                    amount = String(edit.limit / 100)
                }
            }
        }
    }
}
