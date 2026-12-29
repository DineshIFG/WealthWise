import SwiftUI
import WealthWiseCore

/// First start of a new install: the currency (guessed from the region), then an optional income and first goal.
struct SetupView: View {
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @State private var currency = AppSettings.shared.currency
    @State private var type: IncomeType = .monthly
    @State private var income = ""
    @State private var goalName = ""
    @State private var goalAmount = ""

    private var incomeMinor: Int64? { income.isEmpty || type != .monthly ? 0 : parseAmountField(income) }
    private var goalMinor: Int64? { goalAmount.isEmpty ? 0 : parseAmountField(goalAmount) }
    private var hasGoalName: Bool { !goalName.trimmingCharacters(in: .whitespaces).isEmpty }

    private var valid: Bool {
        guard let i = incomeMinor, i >= 0, let g = goalMinor, g >= 0 else { return false }
        return hasGoalName == (g > 0)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("Know what you can spend, wherever you live. Everything stays on this phone.")
                }
                Section("Your currency") {
                    CurrencyPicker(title: "Currency", selection: $currency)
                }
                Section("How do you earn?") {
                    IncomeTypeRows(selected: type) { type = $0 }
                }
                if type == .monthly {
                    Section {
                        TextField("Income a month (\(currency))", text: $income).keyboardType(.decimalPad)
                    } header: {
                        Text("Monthly income (optional)")
                    } footer: {
                        Text("Used to show how much is left to spend each day.")
                    }
                }
                Section {
                    TextField("Goal, for example Emergency fund", text: $goalName)
                    TextField("How much (\(currency))", text: $goalAmount).keyboardType(.decimalPad)
                } header: {
                    Text("Something to save for (optional)")
                } footer: {
                    Text("You can change all of this later.")
                }
                Section {
                    Button("Start", action: finish).disabled(!valid).frame(maxWidth: .infinity)
                }
            }
            .navigationTitle("Welcome")
        }
        .interactiveDismissDisabled()
        .tint(Palette.teal)
    }

    private func finish() {
        settings.setCurrency(currency)
        Store(context: context).setIncomeType(type, settings: settings)
        settings.plannedIncome = incomeMinor ?? 0
        if hasGoalName, let g = goalMinor, g > 0 {
            Store(context: context).addGoal(name: goalName, targetMinor: g, currency: settings.currency, targetDate: nil)
        }
        settings.setupDone = true
    }
}
