import Foundation

/// Small key-value settings stored in UserDefaults.
@MainActor
final class AppSettings: ObservableObject {
    static let shared = AppSettings()
    private let defaults = UserDefaults.standard

    @Published var currency: String { didSet { defaults.set(currency, forKey: "currency") } }
    /// Last successful Gmail sync, nil if never.
    @Published var lastGmailSync: Date? { didSet { defaults.set(lastGmailSync, forKey: "lastGmailSync") } }
    /// OAuth client ID of type "iOS" from your own Google Cloud project.
    @Published var googleClientId: String { didSet { defaults.set(googleClientId, forKey: "googleClientId") } }

    private init() {
        currency = defaults.string(forKey: "currency") ?? "AED"
        lastGmailSync = defaults.object(forKey: "lastGmailSync") as? Date
        let fromPlist = Bundle.main.object(forInfoDictionaryKey: "GoogleClientID") as? String ?? ""
        googleClientId = defaults.string(forKey: "googleClientId") ?? fromPlist
    }

    func setCurrency(_ code: String) {
        let c = String(code.trimmingCharacters(in: .whitespaces).uppercased().prefix(3))
        if !c.isEmpty { currency = c }
    }
}
