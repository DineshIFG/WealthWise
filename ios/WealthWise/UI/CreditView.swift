import SwiftData
import SwiftUI
import WealthWiseCore

private func balanceText(_ minor: Int64, _ currency: String) -> String {
    if minor == 0 { return "settled" }
    return minor > 0 ? "owes you \(money(minor, currency))" : "you owe \(money(-minor, currency))"
}

private func balanceColor(_ minor: Int64) -> Color {
    if minor == 0 { return .secondary }
    return minor > 0 ? Palette.positive : Palette.danger
}

/// The credit book: who owes the user, and who the user owes.
struct CreditView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Query(sort: \CreditPersonRecord.name) private var people: [CreditPersonRecord]
    @Query private var entries: [CreditEntryRecord]
    @State private var addingNew = false
    @State private var adding: CreditPersonRecord?

    private func balance(_ p: CreditPersonRecord) -> Int64 {
        entries.filter { $0.personUid == p.uid }.reduce(Int64(0)) { $0 + $1.amountMinor }
    }

    var body: some View {
        List {
            if people.isEmpty {
                Text("Nobody in your credit book yet. Tap + when you sell on credit, lend money, or take something to pay later.")
                    .foregroundStyle(.secondary)
            } else {
                totals
            }
            Section {
                // Settled people go last.
                ForEach(people.filter { balance($0) != 0 } + people.filter { balance($0) == 0 }) { p in row(p) }
            }
        }
        .toolbar {
            Button { addingNew = true } label: { Image(systemName: "plus") }.accessibilityLabel("Add to the credit book")
        }
        .sheet(isPresented: $addingNew) { CreditEntrySheet(person: nil, balance: 0, lastWasLoan: false) }
        .sheet(item: $adding) { p in CreditEntrySheet(person: p, balance: balance(p), lastWasLoan: lastWasLoan(p)) }
    }

    private func lastWasLoan(_ p: CreditPersonRecord) -> Bool {
        entries.filter { $0.personUid == p.uid }.max { $0.createdAt < $1.createdAt }?.loan ?? false
    }

    private var totals: some View {
        let balances = people.filter { $0.currency == settings.currency }.map(balance)
        let owedToMe = balances.filter { $0 > 0 }.reduce(Int64(0), +)
        let iOwe: Int64 = -balances.filter { $0 < 0 }.reduce(Int64(0), +)
        return Section {
            LabeledContent("Owed to you") { Text(money(owedToMe, settings.currency)).bold().foregroundStyle(Palette.positive) }
            LabeledContent("You owe") { Text(money(iOwe, settings.currency)).bold().foregroundStyle(iOwe > 0 ? Palette.danger : Color.primary) }
        }
    }

    private func row(_ p: CreditPersonRecord) -> some View {
        let b = balance(p)
        return NavigationLink {
            CreditPersonView(person: p)
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(p.name).fontWeight(.semibold)
                    Text(balanceText(b, p.currency)).font(.subheadline).foregroundStyle(balanceColor(b))
                    if b != 0, let day = p.remindEpochDay {
                        Text("Reminder: \(dueLabel(LocalDate(epochDay: day), state.today))").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                Button(b == 0 ? "Add" : "Paid") { adding = p }.buttonStyle(.bordered)
            }
        }
    }
}

private struct CreditPersonView: View {
    let person: CreditPersonRecord
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @Query private var all: [CreditEntryRecord]
    @State private var adding = false
    @State private var confirmDelete = false
    /// Copied so nothing reads the record while it is being deleted.
    @State private var uid: UUID?
    @State private var currency = ""
    @State private var name = ""
    @State private var remind = false
    @State private var remindOn = Date()

    private var entries: [CreditEntryRecord] {
        all.filter { $0.personUid == uid }.sorted { ($0.epochDay, $0.createdAt) > ($1.epochDay, $1.createdAt) }
    }

    var body: some View {
        let balance = entries.reduce(Int64(0)) { $0 + $1.amountMinor }
        List {
            Section {
                Text("Balance: \(balanceText(balance, currency))")
                    .font(.headline).foregroundStyle(balanceColor(balance))
                Button("Add an entry") { adding = true }
            }
            Section {
                Toggle("Remind me", isOn: $remind)
                if remind { DatePicker("On", selection: $remindOn, displayedComponents: .date) }
            }
            Section("Entries") {
                ForEach(entries) { e in entryRow(e) }
                    .onDelete { offsets in
                        let shown = entries
                        for i in offsets { Store(context: context).deleteCreditEntry(shown[i]) }
                    }
            }
            Section {
                Button("Delete person", role: .destructive) { confirmDelete = true }
            }
        }
        .navigationTitle(name)
        .sheet(isPresented: $adding) { CreditEntrySheet(person: person, balance: balance, lastWasLoan: entries.first?.loan ?? false) }
        .confirmationDialog("Delete \(name) and all entries?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) {
                let p = person
                dismiss()
                Store(context: context).deleteCreditPerson(p)
                reschedule(ask: false)
            }
        } message: {
            Text("Payments already recorded stay in Spending.")
        }
        .onAppear(perform: load)
        .onChange(of: remind) { _, on in saveReminder(ask: on) }
        .onChange(of: remindOn) { _, _ in saveReminder(ask: false) }
    }

    private func entryRow(_ e: CreditEntryRecord) -> some View {
        let detail = [LocalDate(epochDay: e.epochDay).longTitle, e.loan ? "loan" : nil, e.note].compactMap { $0 }.joined(separator: " · ")
        return VStack(alignment: .leading, spacing: 2) {
            Text((e.amountMinor > 0 ? "+" : "") + money(e.amountMinor, currency)).foregroundStyle(balanceColor(e.amountMinor))
            Text(detail).font(.caption).foregroundStyle(.secondary)
        }
    }

    private func load() {
        guard uid == nil else { return }
        uid = person.uid
        currency = person.currency
        name = person.name
        if let day = person.remindEpochDay {
            remindOn = LocalDate(epochDay: day).localDate
            remind = true
        } else {
            remindOn = LocalDate.today().plusDays(7).localDate
        }
    }

    private func saveReminder(ask: Bool) {
        let day: Int? = remind ? LocalDate.from(remindOn).epochDay : nil
        guard person.remindEpochDay != day else { return }
        person.remindEpochDay = day
        try? context.save()
        reschedule(ask: ask)
    }

    private func reschedule(ask: Bool) {
        Task {
            if ask { await BudgetNotifier.requestPermission() }
            await ReminderScheduler.refresh(context: WealthWiseApp.container.mainContext, settings: settings)
        }
    }
}

private struct CreditEntrySheet: View {
    /// Nil adds someone new.
    let person: CreditPersonRecord?
    let balance: Int64
    let lastWasLoan: Bool
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var loaded = false
    @State private var name = ""
    @State private var currency = ""
    @State private var action: CreditAction = .gave
    @State private var amount = ""
    @State private var loan = false
    @State private var money: MoneyChoice = .cash
    @State private var date = Date()
    @State private var note = ""

    private enum MoneyChoice: Hashable { case cash, bank, none }

    private var minor: Int64? { parseAmountField(amount).flatMap { $0 > 0 ? $0 : nil } }
    private var movesMoney: Bool { loan || !action.isNewDebt }
    private var wallet: Wallet? {
        guard movesMoney else { return nil }
        switch money {
        case .cash: return .cash
        case .bank: return .bank
        case .none: return nil
        }
    }
    /// Someone new has no debt to pay back yet.
    private var actions: [CreditAction] { CreditAction.allCases.filter { person != nil || $0.isNewDebt } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if person == nil { TextField("Name", text: $name) }
                    Picker("What happened", selection: $action) {
                        ForEach(actions, id: \.self) { a in Text(a.label).tag(a) }
                    }
                    TextField("Amount (\(currency))", text: $amount).keyboardType(.decimalPad)
                }
                Section {
                    Picker("For", selection: $loan) {
                        Text("Goods or work").tag(false)
                        Text("Money loan").tag(true)
                    }
                    .pickerStyle(.segmented)
                    if movesMoney {
                        Picker("Money", selection: $money) {
                            Text("Cash").tag(MoneyChoice.cash)
                            Text("Bank").tag(MoneyChoice.bank)
                            Text("Only in the book").tag(MoneyChoice.none)
                        }
                        .pickerStyle(.segmented)
                    }
                } footer: {
                    Text(effectText)
                }
                Section {
                    if person == nil { CurrencyPicker(title: "Currency", selection: $currency) }
                    DatePicker("Date", selection: $date, in: ...Date(), displayedComponents: .date)
                    TextField("Note (optional)", text: $note)
                }
            }
            .navigationTitle(person == nil ? "Credit book" : name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add", action: save).disabled(minor == nil || name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear(perform: load)
        }
    }

    /// Says what the entry does outside the credit book.
    private var effectText: String {
        if !loan && action == .gave { return "It becomes income when they pay you." }
        if !loan && action == .took { return "It becomes a cost when you pay." }
        guard let wallet else { return "Your income, costs and cash stay as they are." }
        if loan { return wallet == .cash ? "Changes your cash, but is not income or a cost." : "Not income or a cost." }
        return action == .theyPaid ? "Added to your income." : "Added to your costs."
    }

    private func load() {
        // Also called when coming back from the currency list.
        guard !loaded else { return }
        loaded = true
        name = person?.name ?? ""
        currency = person?.currency ?? settings.currency
        action = CreditAction.suggested(balance)
        // Paying back a loan is not income or a cost, so repayments start from what the last debt was.
        loan = lastWasLoan
    }

    private func save() {
        guard let minor else { return }
        let store = Store(context: context)
        let p = person ?? store.addCreditPerson(name: name, currency: currency)
        store.addCredit(p, action: action, date: LocalDate.from(date), amountMinor: minor, loan: loan, wallet: wallet, note: note,
                        purpose: settings.incomeType == .business ? .business : .personal)
        dismiss()
    }
}
