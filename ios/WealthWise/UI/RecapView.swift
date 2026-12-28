import Charts
import SwiftData
import SwiftUI
import WealthWiseCore

/// The week in four pages.
struct RecapView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.dismiss) private var dismiss
    @Query private var txs: [TxRecord]
    @Query private var cats: [CategoryRecord]
    @Query private var bills: [BillRecord]
    @Query private var goals: [GoalRecord]
    @Query private var entries: [GoalEntryRecord]
    @Query private var budgetRecords: [BudgetRecord]
    @State private var page = 0

    private var cur: String { settings.currency }
    private let lastPage = 3

    var body: some View {
        let recap = WeeklyRecap.build(txs.map(\.datedItem), start: WeeklyRecap.week(for: state.today), currency: cur)
        NavigationStack {
            Group {
                if let recap {
                    VStack {
                        TabView(selection: $page) {
                            total(recap).tag(0)
                            days(recap).tag(1)
                            categories(recap).tag(2)
                            month.tag(3)
                        }
                        .tabViewStyle(.page(indexDisplayMode: .always))
                        .indexViewStyle(.page(backgroundDisplayMode: .always))
                        Button(page < lastPage ? "Next" : "Done") {
                            if page < lastPage { withAnimation { page += 1 } } else { dismiss() }
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                        .padding()
                    }
                    .navigationTitle("\(recap.start.shortTitle) to \(recap.end.shortTitle)")
                } else {
                    Text("No spending recorded for last week.").foregroundStyle(.secondary)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .tint(Palette.teal)
    }

    private func pageBody<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text(title).font(.title2.bold())
                content()
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(24)
        }
    }

    private func total(_ r: WeeklyRecap) -> some View {
        pageBody("You spent") {
            Text(money(r.totalMinor, cur)).font(.largeTitle.bold())
            Text("\(r.count) payment\(r.count == 1 ? "" : "s") this week")
            changeText(r.changePercent)
        }
    }

    private func changeText(_ change: Int?) -> Text {
        guard let change else { return Text("Nothing to compare with the week before yet.") }
        if change == 0 { return Text("About the same as the week before.") }
        if change < 0 { return Text("\(-change)% less than the week before. Well done!").foregroundStyle(Palette.positive) }
        return Text("\(change)% more than the week before.").foregroundStyle(Palette.warning)
    }

    private func days(_ r: WeeklyRecap) -> some View {
        pageBody("Day by day") {
            Chart(r.byDay, id: \.date) { d in
                BarMark(x: .value("Day", String(d.date.shortTitle.prefix(3))), y: .value("Spent", Double(d.minor) / 100))
                    .foregroundStyle(Palette.teal)
            }
            .frame(height: 220)
            Text(noSpendText(r.noSpendDays))
        }
    }

    private func noSpendText(_ n: Int) -> String {
        switch n {
        case 0: return "You spent something every day."
        case 1: return "1 day with no spending."
        default: return "\(n) days with no spending."
        }
    }

    private func categories(_ r: WeeklyRecap) -> some View {
        pageBody("Where it went") {
            ForEach(r.topCategories, id: \.name) { c in
                HStack {
                    ColorDot(color: categoryColor(c.name, cats), size: 14)
                    Text(c.name)
                    Spacer()
                    Text(money(c.minor, cur)).fontWeight(.semibold)
                }
            }
            if let b = r.biggest {
                Text("Biggest payment").font(.subheadline).foregroundStyle(.secondary).padding(.top, 12)
                Text("\(b.item.merchant): \(money(b.item.amountMinor, cur)), \(b.date.shortTitle)")
            }
        }
    }

    private var month: some View {
        let left = LeftToSpend.current(txs: txs, bills: bills, goals: goals, entries: entries, settings: settings, today: state.today)
        let limits = Dictionary(budgetRecords.map { ($0.category, $0.limitMinor) }, uniquingKeysWith: { a, _ in a })
        let budgets = Summaries.budgets(txs.map(\.spendItem), state.today.yearMonth, limits: limits, currency: cur)
        let tight = budgets.filter { $0.level != .ok }
        return pageBody("The rest of the month") {
            if let left {
                if left.leftMinor >= 0 {
                    Text("\(money(left.perDayMinor, cur)) a day").font(.largeTitle.bold())
                    Text("left to spend after bills and savings.")
                } else {
                    Text("\(money(-left.leftMinor, cur)) over").font(.largeTitle.bold()).foregroundStyle(Palette.danger)
                    Text("your income, after bills and savings.")
                }
            }
            if !tight.isEmpty {
                Text("Budgets to watch").font(.subheadline).foregroundStyle(.secondary)
                ForEach(tight, id: \.category) { b in
                    Text("\(b.category): \(Int(b.fraction * 100))% used")
                        .foregroundStyle(b.level == .over ? Palette.danger : Palette.warning)
                }
            } else if !budgets.isEmpty {
                Text("All your budgets are on track.").foregroundStyle(Palette.positive)
            } else if left == nil {
                Text("Set a monthly income in Settings, or a budget in Plan, to see how the month is going.")
            }
        }
    }
}
