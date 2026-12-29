import Foundation
import WealthWiseCore

/// Small key-value settings stored in UserDefaults. Per-inbox Gmail state lives in EmailAccountRecord.
@MainActor
final class AppSettings: ObservableObject {
    static let shared = AppSettings()
    private let defaults = UserDefaults.standard

    /// The app currency: totals, budgets and the cash wallet are shown in it.
    @Published var currency: String { didSet { defaults.set(currency, forKey: "currency") } }
    /// On (default): an ATM withdrawal moves money from the bank into the cash wallet and is not spending.
    @Published var treatAtmAsCash: Bool { didSet { defaults.set(treatAtmAsCash, forKey: "treatAtmAsCash") } }
    /// Last sync of the single-account version. Only read to move that inbox to EmailAccountRecord.
    @Published var lastGmailSync: Date? { didSet { defaults.set(lastGmailSync, forKey: "lastGmailSync") } }
    /// OAuth client ID of type "iOS" from your own Google Cloud project.
    @Published var googleClientId: String { didSet { defaults.set(googleClientId, forKey: "googleClientId") } }
    /// Notify when a category reaches 80% and 100% of its monthly budget.
    @Published var budgetAlerts: Bool { didSet { defaults.set(budgetAlerts, forKey: "budgetAlerts") } }

    /// False on a new install until the user has chosen a currency on the setup screen.
    @Published var setupDone: Bool { didSet { defaults.set(setupDone, forKey: "setupDone") } }
    /// What the user expects to earn each month, in the app currency. 0 when not set.
    @Published var plannedIncome: Int64 { didSet { defaults.set(plannedIncome, forKey: "plannedIncome") } }
    @Published var incomeType: IncomeType { didSet { defaults.set(incomeType.rawValue, forKey: "incomeType") } }
    @Published var billReminders: Bool { didSet { defaults.set(billReminders, forKey: "billReminders") } }
    @Published var checkInReminder: Bool { didSet { defaults.set(checkInReminder, forKey: "checkInReminder") } }
    @Published var weeklyRecap: Bool { didSet { defaults.set(weeklyRecap, forKey: "weeklyRecap") } }
    @Published private(set) var streak: CheckInStreak

    func checkIn(_ today: LocalDate) {
        streak = streak.checkIn(today)
        defaults.set(streak.lastDay?.epochDay, forKey: "checkInDay")
        defaults.set(streak.count, forKey: "checkInCount")
        defaults.set(streak.best, forKey: "checkInBest")
    }

    /// Keys of budget alerts already shown (see BudgetAlerts.key), current month only.
    var sentBudgetAlerts: Set<String> {
        get { Set(defaults.stringArray(forKey: "sentBudgetAlerts") ?? []) }
        set { defaults.set(Array(newValue).sorted(), forKey: "sentBudgetAlerts") }
    }

    /// Version of the one-time data fix-ups in AppMigrations that already ran.
    var dataVersion: Int {
        get { defaults.integer(forKey: "dataVersion") }
        set { defaults.set(newValue, forKey: "dataVersion") }
    }

    private init() {
        // Installs from before the setup screen used AED without saving it: keep that for them.
        let saved = defaults.string(forKey: "currency")
        let usedBefore = saved != nil || defaults.integer(forKey: "dataVersion") > 0 || defaults.object(forKey: "lastGmailSync") != nil
            || defaults.string(forKey: "googleClientId") != nil
        let done = defaults.object(forKey: "setupDone") as? Bool ?? usedBefore
        defaults.set(done, forKey: "setupDone")
        if done && saved == nil { defaults.set("AED", forKey: "currency") }
        setupDone = done
        currency = saved ?? (done ? "AED" : Currencies.forCountry(Locale.current.region?.identifier) ?? "USD")
        plannedIncome = (defaults.object(forKey: "plannedIncome") as? NSNumber)?.int64Value ?? 0
        incomeType = IncomeType(rawValue: defaults.string(forKey: "incomeType") ?? "") ?? .monthly
        billReminders = defaults.object(forKey: "billReminders") as? Bool ?? true
        checkInReminder = defaults.object(forKey: "checkInReminder") as? Bool ?? true
        weeklyRecap = defaults.object(forKey: "weeklyRecap") as? Bool ?? true
        streak = CheckInStreak(lastDay: (defaults.object(forKey: "checkInDay") as? Int).map { LocalDate(epochDay: $0) },
                               count: defaults.integer(forKey: "checkInCount"), best: defaults.integer(forKey: "checkInBest"))
        treatAtmAsCash = defaults.object(forKey: "treatAtmAsCash") as? Bool ?? true
        budgetAlerts = defaults.object(forKey: "budgetAlerts") as? Bool ?? true
        lastGmailSync = defaults.object(forKey: "lastGmailSync") as? Date
        let fromPlist = Bundle.main.object(forInfoDictionaryKey: "GoogleClientID") as? String ?? ""
        googleClientId = defaults.string(forKey: "googleClientId") ?? fromPlist
    }

    func setCurrency(_ code: String) {
        if let c = Currencies.normalize(code) { currency = c }
    }
}
