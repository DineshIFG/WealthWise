import SwiftData
import SwiftUI
import WealthWiseCore

struct HomeView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query(sort: [SortDescriptor(\TxRecord.epochDay, order: .reverse), SortDescriptor(\TxRecord.createdAt, order: .reverse)])
    private var txs: [TxRecord]
    @Query(sort: [SortDescriptor(\CategoryRecord.sortOrder), SortDescriptor(\CategoryRecord.name)]) private var cats: [CategoryRecord]
    @Query private var budgetRecords: [BudgetRecord]

    var body: some View {
        NavigationStack {
            Group {
                if txs.isEmpty { welcome } else { content }
            }
            .navigationTitle("WealthWise")
        }
    }

    private var welcome: some View {
        VStack(spacing: 12) {
            Text("Welcome to WealthWise").font(.title2.bold())
            Text("Connect Gmail or import a CSV to see your spending.").foregroundStyle(.secondary).multilineTextAlignment(.center)
            Button("Get started") { state.tab = .settings }.buttonStyle(.borderedProminent)
        }
        .padding(32)
    }

    private var content: some View {
        let cur = settings.currency
        let items = txs.map(\.spendItem)
        let summary = Summaries.month(items, state.month)
        let budgets = Summaries.budgets(items, state.month,
                                        limits: Dictionary(budgetRecords.map { ($0.category, $0.limitMinor) }, uniquingKeysWith: { a, _ in a }),
                                        currency: cur)
        let alerts = budgets.filter { $0.level != .ok }
        let recent = txs.filter { $0.yearMonth == state.month.key }.prefix(5)
        let net = summary.incomeMinor - summary.totalMinor

        return List {
            MonthBar()
            Section {
                HStack(spacing: 16) {
                    ZStack {
                        Donut(slices: summary.byCategory.map { Donut.Slice(name: $0.name, color: categoryColor($0.name, cats), value: $0.minor) })
                        Text("\(summary.byCategory.count)\ncategories").font(.caption2).multilineTextAlignment(.center)
                    }
                    .frame(width: 120, height: 120)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Spent").font(.subheadline).foregroundStyle(.secondary)
                        Text(money(summary.totalMinor, cur)).font(.title2.bold()).minimumScaleFactor(0.6).lineLimit(1)
                        Text("Income").font(.subheadline).foregroundStyle(.secondary).padding(.top, 4)
                        Text(money(summary.incomeMinor, cur)).font(.headline).foregroundStyle(Palette.positive)
                        Text("Left over \(money(net, cur))").font(.caption).foregroundStyle(net < 0 ? Palette.danger : .secondary)
                    }
                }
                .padding(.vertical, 4)
            }
            if !alerts.isEmpty {
                Section("Budget alerts") {
                    ForEach(alerts, id: \.category) { b in
                        let over = b.level == .over
                        Text(over ? "\(b.category): over budget by \(money(-b.remaining.minor, cur))"
                                  : "\(b.category): \(Int(b.fraction * 100))% used, \(money(b.remaining.minor, cur)) left")
                            .foregroundStyle(over ? Palette.danger : Palette.warning)
                    }
                }
            }
            Section("By category") {
                ForEach(summary.byCategory, id: \.name) { c in
                    HStack {
                        ColorDot(color: categoryColor(c.name, cats))
                        Text(c.name)
                        Spacer()
                        Text("\(summary.totalMinor > 0 ? c.minor * 100 / summary.totalMinor : 0)%").foregroundStyle(.secondary)
                        Text(money(c.minor, cur)).fontWeight(.medium)
                    }
                }
            }
            Section {
                ForEach(Array(recent)) { TransactionRow(t: $0, categories: cats) }
            } header: {
                HStack {
                    Text("Recent")
                    Spacer()
                    Button("See all") { state.tab = .spending }.font(.caption).textCase(nil)
                }
            }
        }
    }
}
