import Charts
import SwiftData
import SwiftUI
import WealthWiseCore

struct SummaryView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query private var txs: [TxRecord]
    @Query(sort: [SortDescriptor(\CategoryRecord.sortOrder), SortDescriptor(\CategoryRecord.name)]) private var cats: [CategoryRecord]

    var body: some View {
        let cur = settings.currency
        let items = txs.map(\.spendItem)
        let summary = Summaries.month(items, state.month, currency: cur)
        // Spending totals for the last 6 months ending at the selected month.
        let trend = (0...5).reversed().map { back -> TrendPoint in
            let ym = state.month.minusMonths(back)
            return TrendPoint(month: ym, total: Summaries.month(items, ym, currency: cur).totalMinor)
        }

        NavigationStack {
            List {
                MonthBar()
                Section("Spending, last 6 months") {
                    Chart(trend) { p in
                        BarMark(x: .value("Month", p.month.shortName), y: .value("Spent", Double(p.total) / 100))
                            .foregroundStyle(p.month == state.month ? Palette.teal : Palette.teal.opacity(0.35))
                            .cornerRadius(6)
                    }
                    .chartYAxis(.hidden)
                    .frame(height: 160)
                }
                Section {
                    HStack {
                        VStack(alignment: .leading) {
                            Text("Spent").font(.caption).foregroundStyle(.secondary)
                            Text(money(summary.totalMinor, cur)).bold()
                        }
                        Spacer()
                        VStack(alignment: .trailing) {
                            Text("Income").font(.caption).foregroundStyle(.secondary)
                            Text(money(summary.incomeMinor, cur)).bold().foregroundStyle(Palette.positive)
                        }
                    }
                }
                Section("Categories") {
                    if summary.byCategory.isEmpty { Text("No spending this month").foregroundStyle(.secondary) }
                    ForEach(summary.byCategory, id: \.name) { c in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                ColorDot(color: categoryColor(c.name, cats))
                                Text(c.name)
                                Spacer()
                                Text(money(c.minor, cur)).fontWeight(.medium)
                            }
                            ProgressView(value: summary.totalMinor > 0 ? Double(c.minor) / Double(summary.totalMinor) : 0)
                                .tint(categoryColor(c.name, cats))
                        }
                    }
                }
                Section("Top merchants") {
                    ForEach(Array(summary.topMerchants.enumerated()), id: \.offset) { i, m in
                        HStack {
                            Text("\(i + 1). \(m.name)").lineLimit(1)
                            Spacer()
                            Text(money(m.minor, cur))
                        }
                    }
                }
            }
            .navigationTitle("Summary")
        }
    }
}

private struct TrendPoint: Identifiable {
    let month: YearMonth
    let total: Int64
    var id: Int { month.key }
}
