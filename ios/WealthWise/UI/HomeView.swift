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
    @State private var addingPayment = false
    @State private var addingCash = false
    @State private var addingCost = false

    var body: some View {
        NavigationStack {
            Group {
                if txs.isEmpty {
                    List {
                        welcome
                        NowSections(onAddPayment: { addingPayment = true }, onAddCost: { addingCost = true })
                    }
                } else {
                    content
                }
            }
            .navigationTitle("WealthWise")
            .sheet(isPresented: $addingPayment) { AddPaymentSheet(cats: cats) }
            .sheet(isPresented: $addingCash) { AddCashSheet() }
            .sheet(isPresented: $addingCost) { AddPaymentSheet(cats: cats, initialPurpose: .business) }
        }
    }

    private var welcome: some View {
        VStack(spacing: 12) {
            Text("Welcome to WealthWise").font(.title2.bold())
            Text("Add a payment, connect your Gmail inboxes or import a CSV to see your spending.")
                .foregroundStyle(.secondary).multilineTextAlignment(.center)
            Button("Add a payment") { addingPayment = true }.buttonStyle(.borderedProminent)
            Button("Connect email") { state.tab = .settings }.buttonStyle(.borderless)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
    }

    /// Cash in hand: withdrawals and cash added, minus cash payments.
    @ViewBuilder
    private func cashWallet(_ balances: [String: Int64]?, cur: String, summary: MonthSummary) -> some View {
        if let balances {
            let main = balances[cur] ?? 0
            VStack(alignment: .leading, spacing: 4) {
                Text(money(main, cur)).font(.title3.bold()).foregroundStyle(main < 0 ? Palette.danger : .primary)
                ForEach(balances.filter { $0.key != cur && $0.value != 0 }.sorted { $0.key < $1.key }, id: \.key) { entry in
                    Text(money(entry.value, entry.key)).font(.subheadline)
                }
                Text("This month: \(money(summary.cashInMinor, cur)) in, \(money(summary.cashSpentMinor, cur)) spent in cash")
                    .font(.caption).foregroundStyle(.secondary)
                if main < 0 {
                    Text("More cash spent than withdrawn. Add the cash you already had with Add cash.")
                        .font(.caption).foregroundStyle(Palette.danger)
                }
            }
        } else {
            Text("Track cash: ATM withdrawals from your emails land here, and the cash payments you add come out of it.")
                .font(.footnote).foregroundStyle(.secondary)
        }
        HStack {
            Button("Add cash payment") { addingPayment = true }.buttonStyle(.borderedProminent)
            Button("Add cash") { addingCash = true }.buttonStyle(.bordered)
        }
    }

    private var content: some View {
        let cur = settings.currency
        let items = txs.map(\.spendItem)
        let summary = Summaries.month(items, state.month, currency: cur)
        let cash: [String: Int64]? = CashWallet.hasActivity(items) ? CashWallet.balances(items) : nil
        let budgets = Summaries.budgets(items, state.month,
                                        limits: Dictionary(budgetRecords.map { ($0.category, $0.limitMinor) }, uniquingKeysWith: { a, _ in a }),
                                        currency: cur)
        let alerts = budgets.filter { $0.level != .ok }
        let recent = txs.filter { $0.yearMonth == state.month.key }.prefix(5)
        let net = summary.incomeMinor - summary.totalMinor

        return List {
            MonthBar()
            // Only about now, so not shown while looking back at an older month.
            if state.month == state.today.yearMonth { NowSections(onAddPayment: { addingPayment = true }, onAddCost: { addingCost = true }) }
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
                if !summary.otherCurrencies.isEmpty {
                    Text("Also spent, not in totals: " + summary.otherCurrencies.map { money($0.minor, $0.name) }.joined(separator: ", "))
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            Section("Cash wallet") {
                cashWallet(cash, cur: cur, summary: summary)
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
