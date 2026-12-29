import SwiftData
import SwiftUI
import WealthWiseCore

enum PlanSection: String, CaseIterable, Identifiable {
    case budgets = "Budgets", goals = "Goals", bills = "Bills", credit = "Credit"
    var id: String { rawValue }
}

/// Budgets, savings goals and bills: everything about the months ahead.
struct PlanView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query private var people: [CreditPersonRecord]

    /// The credit book is for people paid by the day or by customers, so a salary doesn't show it.
    private var sections: [PlanSection] {
        let credit = settings.incomeType != .monthly || !people.isEmpty || state.planSection == .credit
        return PlanSection.allCases.filter { $0 != .credit || credit }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Section", selection: $state.planSection) {
                    ForEach(sections) { s in Text(s.rawValue).tag(s) }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
                .padding(.vertical, 8)
                switch state.planSection {
                case .budgets: BudgetsView()
                case .goals: GoalsView()
                case .bills: BillsView()
                case .credit: CreditView()
                }
            }
            .navigationTitle("Plan")
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}

// MARK: Goals

private struct GoalsView: View {
    @EnvironmentObject private var state: AppState
    @Query(sort: \GoalRecord.createdAt) private var goals: [GoalRecord]
    @Query private var entries: [GoalEntryRecord]
    @State private var adding = false
    @State private var editing: GoalRecord?
    @State private var moving: GoalMove?

    var body: some View {
        List {
            if goals.isEmpty {
                Text("Nothing to save for yet. Tap + to add a goal, for example an emergency fund, a trip or a phone.")
                    .foregroundStyle(.secondary)
            }
            ForEach(goals) { g in
                GoalRow(goal: g, plan: g.plan(entries), month: state.today.yearMonth,
                        onEdit: { editing = g },
                        onMove: { add in moving = GoalMove(goal: g, adding: add, savedMinor: g.plan(entries).savedMinor) })
            }
        }
        .toolbar {
            Button { adding = true } label: { Image(systemName: "plus") }.accessibilityLabel("Add goal")
        }
        .sheet(isPresented: $adding) { GoalSheet(goal: nil) }
        .sheet(item: $editing) { g in GoalSheet(goal: g) }
        .sheet(item: $moving) { m in GoalMoveSheet(move: m) }
    }
}

private struct GoalMove: Identifiable {
    let goal: GoalRecord
    let adding: Bool
    let savedMinor: Int64
    let id = UUID()
}

private struct GoalRow: View {
    let goal: GoalRecord
    let plan: GoalPlan
    let month: YearMonth
    let onEdit: () -> Void
    let onMove: (Bool) -> Void

    private var note: String {
        if plan.reached { return "You did it!" }
        guard let date = plan.targetDate else { return "\(money(plan.remainingMinor, goal.currency)) to go" }
        let left = plan.needed(in: month) - plan.saved(in: month)
        let what = left > 0 ? "save \(money(left, goal.currency)) more this month" : "on track this month"
        return "By \(date.longTitle): \(what)"
    }

    var body: some View {
        let color = plan.reached ? Palette.positive : Palette.teal
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(goal.name).fontWeight(.semibold)
                Spacer()
                Text("\(Int(plan.fraction * 100))%").bold().foregroundStyle(color)
            }
            ProgressView(value: plan.fraction).tint(color)
            Text("\(money(plan.savedMinor, goal.currency)) of \(money(plan.targetMinor, goal.currency))").font(.subheadline)
            Text(note).font(.caption).foregroundStyle(.secondary)
            HStack(spacing: 16) {
                Button("Add money") { onMove(true) }
                if plan.savedMinor > 0 { Button("Take out") { onMove(false) } }
                Spacer()
                Button("Edit", action: onEdit)
            }
            .buttonStyle(.borderless)
            .font(.subheadline)
        }
        .padding(.vertical, 4)
    }
}

private struct GoalMoveSheet: View {
    let move: GoalMove
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var amount = ""

    private var minor: Int64? {
        guard let m = parseAmountField(amount), m > 0, move.adding || m <= move.savedMinor else { return nil }
        return m
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Amount (\(move.goal.currency))", text: $amount).keyboardType(.decimalPad)
                } footer: {
                    Text(move.adding ? "WealthWise only keeps count. Move the money in your bank or put the cash aside yourself."
                                     : "\(money(move.savedMinor, move.goal.currency)) saved.")
                }
            }
            .navigationTitle(move.adding ? "Add to \(move.goal.name)" : "Take out of \(move.goal.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(move.adding ? "Add" : "Take out") {
                        if let minor { Store(context: context).addToGoal(move.goal, amountMinor: move.adding ? minor : -minor) }
                        dismiss()
                    }
                    .disabled(minor == nil)
                }
            }
        }
        .presentationDetents([.medium])
    }
}

private struct GoalSheet: View {
    let goal: GoalRecord?
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var amount = ""
    @State private var currency = AppSettings.shared.currency
    @State private var hasDate = false
    @State private var date = Calendar.current.date(byAdding: .month, value: 6, to: Date()) ?? Date()

    private var minor: Int64? { parseAmountField(amount).flatMap { $0 > 0 ? $0 : nil } }
    private var trimmedName: String { name.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        NavigationStack {
            Form {
                TextField("What for", text: $name)
                TextField("How much (\(currency))", text: $amount).keyboardType(.decimalPad)
                Toggle("I want it by a date", isOn: $hasDate)
                if hasDate { DatePicker("By", selection: $date, displayedComponents: .date) }
                if let goal {
                    Button("Delete goal", role: .destructive) {
                        dismiss()
                        Store(context: context).deleteGoal(goal)
                    }
                }
            }
            .navigationTitle(goal == nil ? "New savings goal" : "Edit goal")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save).disabled(minor == nil || trimmedName.isEmpty)
                }
            }
            .onAppear(perform: load)
        }
    }

    private func load() {
        guard let goal else { return }
        name = goal.name
        currency = goal.currency
        amount = AmountParser.toInput(goal.targetMinor)
        if let day = goal.targetEpochDay {
            hasDate = true
            date = LocalDate(epochDay: day).localDate
        }
    }

    private func save() {
        guard let minor else { return }
        let target: LocalDate? = hasDate ? LocalDate.from(date) : nil
        if let goal {
            goal.name = trimmedName
            goal.targetMinor = minor
            goal.targetEpochDay = target?.epochDay
            try? context.save()
        } else {
            Store(context: context).addGoal(name: trimmedName, targetMinor: minor, currency: settings.currency, targetDate: target)
        }
        dismiss()
    }
}

// MARK: Bills

/// "today", "tomorrow", "in 5 days", "3 days overdue".
func dueLabel(_ due: LocalDate, _ today: LocalDate) -> String {
    let days = due.epochDay - today.epochDay
    switch days {
    case 0: return "today"
    case 1: return "tomorrow"
    case 2...: return "in \(days) days"
    case -1: return "1 day overdue"
    default: return "\(-days) days overdue"
    }
}

private struct BillsView: View {
    @EnvironmentObject private var state: AppState
    @Query(sort: \BillRecord.nextDueEpochDay) private var bills: [BillRecord]
    @Query(sort: [SortDescriptor(\CategoryRecord.sortOrder), SortDescriptor(\CategoryRecord.name)]) private var cats: [CategoryRecord]
    @State private var adding = false
    @State private var editing: BillRecord?
    @State private var paying: BillRecord?

    var body: some View {
        List {
            if bills.isEmpty {
                Text("No bills yet. Tap + to add rent, electricity, internet or a subscription, and get a reminder the evening before it is due.")
                    .foregroundStyle(.secondary)
            }
            ForEach(bills) { b in
                HStack(spacing: 12) {
                    Button { editing = b } label: { BillRow(bill: b, today: state.today, cats: cats) }
                        .buttonStyle(.plain)
                    Button("Paid") { paying = b }.buttonStyle(.bordered)
                }
            }
        }
        .toolbar {
            Button { adding = true } label: { Image(systemName: "plus") }.accessibilityLabel("Add bill")
        }
        .sheet(isPresented: $adding) { BillSheet(bill: nil, cats: cats) }
        .sheet(item: $editing) { b in BillSheet(bill: b, cats: cats) }
        .sheet(item: $paying) { b in PayBillSheet(bill: b) }
    }
}

private struct BillRow: View {
    let bill: BillRecord
    let today: LocalDate
    let cats: [CategoryRecord]

    private var color: Color {
        if bill.nextDue < today { return Palette.danger }
        return bill.nextDue <= today.plusDays(3) ? Palette.warning : Color.secondary
    }

    var body: some View {
        HStack(spacing: 12) {
            ColorDot(color: categoryColor(bill.category, cats))
            VStack(alignment: .leading, spacing: 2) {
                Text(bill.name).fontWeight(.semibold)
                Text(money(bill.amountMinor, bill.currency)).font(.subheadline)
                Text("\(bill.nextDue.shortTitle), \(dueLabel(bill.nextDue, today)) · \(bill.billFrequency.label.lowercased())\(bill.isBusiness ? " · business" : "")")
                    .font(.caption).foregroundStyle(color)
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }
}

private struct PayBillSheet: View {
    let bill: BillRecord
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @Query private var accounts: [EmailAccountRecord]
    @State private var record = true
    @State private var wallet: Wallet = .bank

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Add \(money(bill.amountMinor, bill.currency)) to my spending", isOn: $record)
                    if record {
                        Picker("Paid with", selection: $wallet) {
                            Text("Card / bank").tag(Wallet.bank)
                            Text("Cash").tag(Wallet.cash)
                        }
                        .pickerStyle(.segmented)
                    }
                } footer: {
                    if !accounts.isEmpty { Text("If your bank emails you about this payment, leave it off: the email adds it.") }
                }
                Text("Next one is due \(bill.plan.due(after: bill.nextDue).longTitle).")
            }
            .navigationTitle("\(bill.name) paid")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Mark as paid") {
                        Store(context: context).payBill(bill, recordFrom: record ? wallet : nil)
                        Task {
                            await BudgetNotifier.check(context: context, settings: settings)
                            await ReminderScheduler.refresh(context: context, settings: settings)
                        }
                        dismiss()
                    }
                }
            }
            // With Gmail connected the bank alert usually adds this payment, so the default avoids counting it twice.
            .onAppear { record = accounts.isEmpty }
        }
        .presentationDetents([.medium, .large])
    }
}

private struct BillSheet: View {
    let bill: BillRecord?
    let cats: [CategoryRecord]
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var loaded = false
    @State private var name = ""
    @State private var amount = ""
    @State private var currency = ""
    @State private var category = ""
    @State private var frequency: BillFrequency = .monthly
    @State private var due = Date()
    @State private var purpose: Purpose = .personal

    private var minor: Int64? { parseAmountField(amount).flatMap { $0 > 0 ? $0 : nil } }
    private var trimmedName: String { name.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        NavigationStack {
            Form {
                TextField("Name, for example Rent", text: $name)
                TextField("Amount", text: $amount).keyboardType(.decimalPad)
                if settings.incomeType == .business || purpose == .business { PurposePicker(selection: $purpose) }
                CurrencyPicker(title: "Currency", selection: $currency)
                CategoryPicker(title: "Category", selection: $category, categories: cats.filter { $0.name != Categorizer.income })
                Picker("Repeats", selection: $frequency) {
                    ForEach(BillFrequency.allCases, id: \.self) { f in Text(f.label).tag(f) }
                }
                DatePicker("Next due", selection: $due, displayedComponents: .date)
                if let bill {
                    Button("Delete bill", role: .destructive) {
                        dismiss()
                        Store(context: context).deleteBill(bill)
                        reschedule()
                    }
                }
            }
            .navigationTitle(bill == nil ? "New bill" : "Edit bill")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save).disabled(minor == nil || trimmedName.isEmpty || category.isEmpty)
                }
            }
            .onAppear(perform: load)
        }
    }

    private func load() {
        // Also called when coming back from the currency list: keep what was typed.
        guard !loaded else { return }
        loaded = true
        if let bill {
            name = bill.name
            amount = AmountParser.toInput(bill.amountMinor)
            currency = bill.currency
            category = bill.category
            frequency = bill.billFrequency
            purpose = bill.isBusiness ? .business : .personal
            due = bill.nextDue.localDate
        } else {
            currency = settings.currency
            category = cats.first { $0.name == "Bills & Utilities" }?.name ?? cats.first?.name ?? Categorizer.other
        }
    }

    private func save() {
        guard let minor else { return }
        let day = LocalDate.from(due)
        if let bill {
            bill.name = trimmedName
            bill.amountMinor = minor
            bill.currency = currency
            bill.category = category
            bill.frequency = frequency.rawValue
            bill.purpose = purpose.rawValue
            // Keep the original day (such as the 31st) unless the date itself was changed.
            if day != bill.nextDue {
                bill.nextDueEpochDay = day.epochDay
                bill.anchorDay = day.day
            }
        } else {
            let new = BillRecord(name: trimmedName, amountMinor: minor, currency: currency, category: category,
                                 frequency: frequency, nextDue: day)
            new.purpose = purpose.rawValue
            context.insert(new)
        }
        try? context.save()
        reschedule()
        dismiss()
    }

    /// The first bill is when the reminder makes sense, so that is when iOS asks for permission.
    private func reschedule() {
        Task {
            if settings.billReminders { await BudgetNotifier.requestPermission() }
            await ReminderScheduler.refresh(context: context, settings: settings)
        }
    }
}
