import Foundation
import SwiftData
import UserNotifications
import WealthWiseCore

/// Local notifications when a category reaches 80% and 100% of its monthly budget (no server).
/// Checked after each Gmail sync (app open, background refresh, Sync all) and after a payment added by hand.
/// Each threshold fires once per category per month; the rules live in WealthWiseCore `BudgetAlerts`.
@MainActor
enum BudgetNotifier {
    static let categoryId = "budget_alert"

    /// Registers the notification category. With previews hidden (Settings → Notifications), iOS shows only
    /// "Budget alert", without the category name or amounts.
    static func registerCategory() {
        let category = UNNotificationCategory(identifier: categoryId, actions: [], intentIdentifiers: [],
                                              hiddenPreviewsBodyPlaceholder: BudgetAlerts.publicTitle, options: [])
        UNUserNotificationCenter.current().setNotificationCategories([category, ReminderScheduler.category])
    }

    static func status() async -> UNAuthorizationStatus {
        await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }

    static func canPost() async -> Bool {
        switch await status() {
        case .authorized, .provisional, .ephemeral: return true
        default: return false
        }
    }

    /// Shows the system prompt the first time; afterwards returns the current answer.
    @discardableResult
    static func requestPermission() async -> Bool {
        if await status() == .notDetermined {
            _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
        }
        return await canPost()
    }

    /// Posts the alerts that are due for this month, in the app currency.
    /// With `silent`, due alerts are only marked as shown (the user just set the limit and sees the bar).
    /// When notifications are off nothing is marked, so the alert still comes once they are allowed.
    static func check(context: ModelContext, settings: AppSettings, silent: Bool = false) async {
        guard settings.budgetAlerts else { return }
        let month = YearMonth.now()
        let budgets = (try? context.fetch(FetchDescriptor<BudgetRecord>())) ?? []
        var sent = BudgetAlerts.keepMonth(settings.sentBudgetAlerts, month)
        guard !budgets.isEmpty else { settings.sentBudgetAlerts = sent; return }
        let key = month.key
        let rows = (try? context.fetch(FetchDescriptor<TxRecord>(predicate: #Predicate { $0.yearMonth == key }))) ?? []
        let limits = Dictionary(budgets.map { ($0.category, $0.limitMinor) }, uniquingKeysWith: { a, _ in a })
        let statuses = Summaries.budgets(rows.map(\.spendItem), month, limits: limits, currency: settings.currency)
        let result = BudgetAlerts.check(statuses, sent: sent)
        guard !result.newKeys.isEmpty else { settings.sentBudgetAlerts = sent; return }
        if !silent {
            guard await canPost() else { return }
            for a in result.alerts { await post(a) }
        }
        sent.formUnion(result.newKeys)
        settings.sentBudgetAlerts = sent
    }

    private static func post(_ a: BudgetAlerts.Alert) async {
        let content = UNMutableNotificationContent()
        content.title = a.title
        content.body = a.body
        content.sound = .default
        content.categoryIdentifier = categoryId
        content.threadIdentifier = categoryId
        content.userInfo = ["open": "budgets"]
        // One notification per category: "exceeded" replaces "at 80%".
        let request = UNNotificationRequest(identifier: "budget.\(a.category)", content: content, trigger: nil)
        try? await UNUserNotificationCenter.current().add(request)
    }
}

/// Shows notifications while the app is open, and opens the right screen when one is tapped.
final class NotificationDelegate: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationDelegate()

    /// Set when the user taps a notification: "budgets", "bills", "recap" or "home".
    @Published var open: String?

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        let open = response.notification.request.content.userInfo["open"] as? String
        Task { @MainActor in
            if let open { self.open = open }
            completionHandler()
        }
    }
}
