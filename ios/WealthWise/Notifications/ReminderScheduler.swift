import Foundation
import SwiftData
import UserNotifications
import WealthWiseCore

/// The evening notifications: bills due tomorrow, the weekly recap on Sunday, and the daily check-in.
/// iOS can't run code at a set time, so the coming ones are scheduled ahead and rebuilt each time the app
/// opens, closes or a reminder setting changes.
@MainActor
enum ReminderScheduler {
    nonisolated static let categoryId = "reminder"
    private static let prefix = "reminder."
    private static let hour = 20

    /// With previews hidden, the lock screen shows no names or amounts.
    nonisolated static var category: UNNotificationCategory {
        UNNotificationCategory(identifier: categoryId, actions: [], intentIdentifiers: [],
                               hiddenPreviewsBodyPlaceholder: "WealthWise reminder", options: [])
    }

    static func refresh(context: ModelContext, settings: AppSettings) async {
        let center = UNUserNotificationCenter.current()
        let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefix) }
        center.removePendingNotificationRequests(withIdentifiers: old)
        guard await BudgetNotifier.canPost() else { return }
        let today = LocalDate.today()

        if settings.billReminders {
            let bills = Store(context: context).bills().sorted { $0.nextDueEpochDay < $1.nextDueEpochDay }
            // iOS keeps at most 64 pending notifications.
            for b in bills.prefix(30) {
                await add("bill.\(b.uid.uuidString)", on: b.nextDue.plusDays(-1), title: "Bill due tomorrow",
                          body: "\(b.name): \(money(b.amountMinor, b.currency))", open: "bills")
            }
        }

        if settings.billReminders {
            let entries = Store(context: context).creditEntries()
            let people = Store(context: context).creditPeople().filter { $0.remindEpochDay != nil }
            for p in people.prefix(20) {
                let balance = entries.filter { $0.personUid == p.uid }.reduce(Int64(0)) { $0 + $1.amountMinor }
                guard balance != 0, let day = p.remindEpochDay else { continue }
                let body = balance > 0 ? "\(p.name) owes you \(money(balance, p.currency))" : "You owe \(p.name) \(money(-balance, p.currency))"
                await add("credit.\(p.uid.uuidString)", on: LocalDate(epochDay: day), title: "Credit book", body: body, open: "credit")
            }
        }

        let sunday = today.monday.plusDays(6)
        var recapDay: LocalDate?
        if settings.weeklyRecap {
            let items = ((try? context.fetch(FetchDescriptor<TxRecord>())) ?? []).map(\.datedItem)
            if WeeklyRecap.build(items, start: today.monday, currency: settings.currency) != nil {
                recapDay = sunday
                await add("recap", on: sunday, title: "Your week in money is ready",
                          body: "See where it went and how it compares with last week.", open: "recap")
            }
        }

        if settings.checkInReminder {
            for n in 0..<7 {
                let day = today.plusDays(n)
                // At most one "come back" notification an evening, bills aside.
                guard day != recapDay, settings.streak.remind(on: day) else { continue }
                await add("checkin.\(day)", on: day, title: settings.incomeType == .business ? "Close your day" : "Check today's spending",
                          body: "It takes a few seconds: is everything there?", open: "home")
            }
        }
    }

    private static func add(_ id: String, on day: LocalDate, title: String, body: String, open: String) async {
        let when = DateComponents(year: day.year, month: day.month, day: day.day, hour: hour)
        guard let date = Calendar.current.date(from: when), date > Date() else { return }
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.categoryIdentifier = categoryId
        content.userInfo = ["open": open]
        let trigger = UNCalendarNotificationTrigger(dateMatching: when, repeats: false)
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: prefix + id, content: content, trigger: trigger))
    }
}
