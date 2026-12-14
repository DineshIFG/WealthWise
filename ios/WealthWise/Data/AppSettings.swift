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
        currency = defaults.string(forKey: "currency") ?? "AED"
        treatAtmAsCash = defaults.object(forKey: "treatAtmAsCash") as? Bool ?? true
        budgetAlerts = defaults.object(forKey: "budgetAlerts") as? Bool ?? true
        lastGmailSync = defaults.object(forKey: "lastGmailSync") as? Date
        let fromPlist = Bundle.main.object(forInfoDictionaryKey: "GoogleClientID") as? String ?? ""
        googleClientId = defaults.string(forKey: "googleClientId") ?? fromPlist
    }

    /// Parser version used by the last sync of an inbox; see EmailParsers.parserVersion.
    func parserVersion(_ email: String) -> Int { defaults.object(forKey: "parserVersion:\(email)") as? Int ?? 1 }

    func setParserVersion(_ email: String, _ version: Int) { defaults.set(version, forKey: "parserVersion:\(email)") }

    func setCurrency(_ code: String) {
        if let c = Currencies.normalize(code) { currency = c }
    }
}
