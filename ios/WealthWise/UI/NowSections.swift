import SwiftData
import SwiftUI
import UserNotifications
import WealthWiseCore

/// The part of Home about today: left to spend, the check-in, the weekly recap, bills and goals.
struct NowSections: View {
    let onAddPayment: () -> Void
    let onAddCost: () -> Void
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query private var txs: [TxRecord]
    @Query(sort: \BillRecord.nextDueEpochDay) private var bills: [BillRecord]
    @Query(sort: \GoalRecord.createdAt) private var goals: [GoalRecord]
    @Query private var entries: [GoalEntryRecord]
    @State private var editingIncome = false
    @State private var addingIncome = false

    var body: some View {
        switch settings.incomeType {
        case .monthly: EmptyView()
        case .daily: DailyIncomeSection()
        case .business: BusinessSection(onAddCost: onAddCost)
        }
        leftSection
        // A business closes its day instead.
        if settings.incomeType != .business { checkInSection }
        recapSection
        billsSection
        goalsSection
    }

    private var cur: String { settings.currency }

    @ViewBuilder
    private var leftSection: some View {
        let left = LeftToSpend.current(txs: txs, bills: bills, goals: goals, entries: entries, settings: settings, today: state.today)
        Section {
            VStack(alignment: .leading, spacing: 4) {
                if let left {
                    LeftToSpendText(left: left, cur: cur)
                } else if settings.incomeType != .monthly {
                    Text("Add what you earn with + Income to see how much you can spend each day after bills and savings.")
                        .font(.subheadline).foregroundStyle(.secondary)
                } else {
                    Text("Add your monthly income to see how much you can spend each day after bills and savings.")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                if settings.incomeType == .monthly {
                    HStack(spacing: 16) {
                        Button(settings.plannedIncome > 0 ? "Change income" : "Set monthly income") { editingIncome = true }
                        Button("+ Income") { addingIncome = true }
                            .sheet(isPresented: $addingIncome) { AddIncomeSheet() }
                    }
                    .buttonStyle(.borderless)
                    .padding(.top, 4)
                } else if left != nil {
                    Text(averageNote).font(.caption).foregroundStyle(.secondary)
                }
            }
            .sheet(isPresented: $editingIncome) { IncomeSheet() }
        }
    }

    private var averageNote: String {
        guard let average = AverageDay.of(txs.map(\.datedItem), today: state.today, currency: cur) else {
            return "Based on this month's income so far. After a week it uses your average day."
        }
        return "Income so far this month, plus your average day (\(money(average.perDayMinor, cur))) for the days to come."
    }

    private var checkInSection: some View {
        let today = state.today
        let spent = txs.filter { $0.epochDay == today.epochDay && $0.txKind == .spend && $0.amountMinor > 0 }
        let total = spent.filter { $0.currency == cur }.reduce(Int64(0)) { $0 + $1.amountMinor }
        let days = settings.streak.current(today)
        return Section {
            VStack(alignment: .leading, spacing: 8) {
                Text(spent.isEmpty ? "No payments recorded today."
                                   : "Today: \(spent.count) payment\(spent.count == 1 ? "" : "s"), \(money(total, cur)).")
                if settings.streak.checkedIn(today) {
                    Text(settings.streak.best > days ? "Checked. Your best run is \(settings.streak.best) days." : "Checked. See you tomorrow!")
                        .font(.caption).foregroundStyle(.secondary)
                } else {
                    HStack {
                        Button(spent.isEmpty ? "I spent nothing" : "That's all", action: checkIn).buttonStyle(.borderedProminent)
                        Button("Add a payment", action: onAddPayment).buttonStyle(.bordered)
                    }
                }
            }
        } header: {
            HStack {
                Text("Daily check-in")
                Spacer()
                if days > 0 { Text("\(days) day\(days == 1 ? "" : "s") in a row").foregroundStyle(Palette.positive).textCase(nil) }
            }
        }
    }

    private func checkIn() {
        state.today = LocalDate.today()
        settings.checkIn(state.today)
        Task {
            // The first check-in is when an evening reminder makes sense, so that is when iOS asks.
            if settings.checkInReminder { await BudgetNotifier.requestPermission() }
            await ReminderScheduler.refresh(context: WealthWiseApp.container.mainContext, settings: settings)
        }
    }

    @ViewBuilder
    private var recapSection: some View {
        let start = WeeklyRecap.week(for: state.today)
        if let r = WeeklyRecap.build(txs.map(\.datedItem), start: start, currency: cur) {
            Section("Your week in money") {
                Button { state.showRecap = true } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(money(r.totalMinor, cur)) from \(r.start.shortTitle)").foregroundStyle(Color.primary)
                        Text(changeText(r.changePercent)).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }

    private func changeText(_ change: Int?) -> String {
        guard let change, change != 0 else { return "Tap to see it" }
        return change < 0 ? "\(-change)% less than the week before" : "\(change)% more than the week before"
    }

    @ViewBuilder
    private var billsSection: some View {
        let due = bills.filter { $0.nextDue <= state.today.plusDays(7) }
        if !due.isEmpty {
            Section("Bills this week") {
                ForEach(due.prefix(3)) { b in
                    Button { open(.bills) } label: {
                        HStack {
                            Text(b.name)
                            Spacer()
                            Text("\(money(b.amountMinor, b.currency)), \(dueLabel(b.nextDue, state.today))")
                                .foregroundStyle(b.nextDue < state.today ? Palette.danger : Color.secondary)
                        }
                    }
                    .foregroundStyle(.primary)
                }
            }
        }
    }

    private var goalsSection: some View {
        Section("Savings goals") {
            if goals.isEmpty {
                Button("Save for a trip, a phone or an emergency fund") { open(.goals) }
            }
            ForEach(goals.prefix(3)) { g in
                let plan = g.plan(entries)
                Button { open(.goals) } label: {
                    HStack {
                        Text(g.name)
                        Spacer()
                        Text("\(Int(plan.fraction * 100))% of \(money(plan.targetMinor, g.currency))")
                            .foregroundStyle(plan.reached ? Palette.positive : Color.secondary)
                    }
                }
                .foregroundStyle(.primary)
            }
        }
    }

    private func open(_ section: PlanSection) {
        state.planSection = section
        state.tab = .plan
    }
}

extension LeftToSpend {
    /// This month's figure from the stored records. Goals and bills in other currencies are left out, and so are
    /// business bills once the average day has had a month to include them as costs.
    @MainActor
    static func current(txs: [TxRecord], bills: [BillRecord], goals: [GoalRecord], entries: [GoalEntryRecord],
                        settings: AppSettings, today: LocalDate) -> LeftToSpend? {
        let cur = settings.currency
        let key = today.yearMonth.key
        let items = txs.filter { $0.yearMonth == key }.map(\.spendItem)
        let average = settings.incomeType == .monthly ? nil : AverageDay.of(txs.map(\.datedItem), today: today, currency: cur)
        let monthKnown = (average?.days ?? 0) >= 30
        let counted = bills.filter { $0.currency == cur && !($0.isBusiness && monthKnown) }
        return compute(today: today, summary: Summaries.month(items, today.yearMonth, currency: cur),
                       plannedIncomeMinor: settings.plannedIncome,
                       bills: counted.map(\.plan),
                       goals: goals.filter { $0.currency == cur }.map { $0.plan(entries) },
                       average: average)
    }
}

private struct LeftToSpendText: View {
    let left: LeftToSpend
    let cur: String

    private var parts: String {
        var p = ["Income \(money(left.incomeMinor, cur))", "spent \(money(left.spentMinor, cur))"]
        if left.billsMinor > 0 { p.append("bills to pay \(money(left.billsMinor, cur))") }
        if left.goalsMinor > 0 { p.append("savings \(money(left.goalsMinor, cur))") }
        return p.joined(separator: " · ")
    }

    var body: some View {
        if left.leftMinor >= 0 {
            Text("You can spend today").font(.subheadline).foregroundStyle(.secondary)
            Text(money(left.perDayMinor, cur)).font(.title.bold())
            Text("\(money(left.leftMinor, cur)) left for \(left.daysLeft) day\(left.daysLeft == 1 ? "" : "s")").font(.subheadline)
        } else {
            Text("Over this month by").font(.subheadline).foregroundStyle(.secondary)
            Text(money(-left.leftMinor, cur)).font(.title.bold()).foregroundStyle(Palette.danger)
        }
        Text(parts).font(.caption).foregroundStyle(.secondary)
    }
}

struct IncomeSheet: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.dismiss) private var dismiss
    @State private var amount = ""

    private var minor: Int64? { amount.isEmpty ? 0 : parseAmountField(amount).flatMap { $0 >= 0 ? $0 : nil } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Income a month (\(settings.currency))", text: $amount).keyboardType(.decimalPad)
                } footer: {
                    Text("If more than this comes in during a month, the higher amount is used.")
                }
            }
            .navigationTitle("Monthly income")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        if let minor { settings.plannedIncome = minor }
                        dismiss()
                    }
                    .disabled(minor == nil)
                }
            }
            .onAppear { if settings.plannedIncome > 0 { amount = AmountParser.toInput(settings.plannedIncome) } }
        }
        .presentationDetents([.medium])
    }
}

struct IncomeSettings: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @State private var editing = false

    var body: some View {
        Section("How you earn") {
            IncomeTypeRows(selected: settings.incomeType) { Store(context: context).setIncomeType($0, settings: settings) }
            if settings.incomeType == .monthly {
                Button { editing = true } label: {
                    LabeledContent("Income a month", value: settings.plannedIncome > 0 ? money(settings.plannedIncome, settings.currency) : "Not set")
                }
                .foregroundStyle(.primary)
                .sheet(isPresented: $editing) { IncomeSheet() }
            }
        }
    }
}

struct ReminderSettings: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context

    var body: some View {
        Section {
            Toggle("Bills due tomorrow and credit book", isOn: $settings.billReminders)
            Toggle("Daily check-in", isOn: $settings.checkInReminder)
            Toggle("Weekly recap on Sunday", isOn: $settings.weeklyRecap)
        } header: {
            Text("Reminders")
        } footer: {
            Text("Sent at 8 PM. The check-in reminder only comes on days you haven't checked in, and stops after a week away.")
        }
        .onChange(of: [settings.billReminders, settings.checkInReminder, settings.weeklyRecap]) { old, new in
            let turnedOn = zip(old, new).contains { !$0 && $1 }
            Task {
                if turnedOn { await BudgetNotifier.requestPermission() }
                await ReminderScheduler.refresh(context: context, settings: settings)
            }
        }
    }
}
