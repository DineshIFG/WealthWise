import BackgroundTasks
import SwiftData
import SwiftUI
import UserNotifications
import WealthWiseCore

@main
struct WealthWiseApp: App {
    @StateObject private var settings = AppSettings.shared
    @StateObject private var state = AppState()
    @Environment(\.scenePhase) private var scenePhase

    init() {
        UNUserNotificationCenter.current().delegate = NotificationDelegate.shared
        BudgetNotifier.registerCategory()
    }

    // One container for the UI and the background refresh.
    // swiftlint:disable:next force_try
    // New properties all have defaults, so SwiftData migrates stores from older versions by itself;
    // Store.runMigrations then fixes up the data.
    static let container = try! ModelContainer(for: TxRecord.self, CategoryRecord.self, BudgetRecord.self, MerchantRule.self,
                                               EmailAccountRecord.self,
                                               GoalRecord.self, GoalEntryRecord.self, BillRecord.self,
                                               DayCloseRecord.self, CreditPersonRecord.self, CreditEntryRecord.self)

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(settings)
                .environmentObject(state)
                .tint(Palette.teal)
        }
        .modelContainer(Self.container)
        .onChange(of: scenePhase) { _, phase in
            switch phase {
            case .active:
                state.today = LocalDate.today()
                Task {
                    await autoSync()
                    await ReminderScheduler.refresh(context: Self.container.mainContext, settings: settings)
                }
            case .background:
                Self.scheduleBackgroundSync()
                Task { await ReminderScheduler.refresh(context: Self.container.mainContext, settings: settings) }
            default: break
            }
        }
        .backgroundTask(.appRefresh(SyncService.backgroundTaskId)) {
            Self.scheduleBackgroundSync() // keep the chain going
            await Self.backgroundSync()
        }
    }

    /// Sync the connected inboxes when the app is opened, if their last sync is over 15 minutes old.
    @MainActor
    private func autoSync() async {
        guard !state.syncing else { return }
        state.syncing = true
        defer { state.syncing = false }
        if let msg = await SyncService.autoSync(context: Self.container.mainContext, settings: settings) {
            state.status = msg
        }
    }

    @MainActor
    private static func backgroundSync() async {
        _ = await SyncService.autoSync(context: container.mainContext, settings: AppSettings.shared)
    }

    /// Asks iOS to wake the app in about 4 hours. iOS decides the real time (it learns when you use the app).
    nonisolated static func scheduleBackgroundSync() {
        let request = BGAppRefreshTaskRequest(identifier: SyncService.backgroundTaskId)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 4 * 60 * 60)
        try? BGTaskScheduler.shared.submit(request)
    }
}

/// Screen-independent state: the selected month and the status line.
@MainActor
final class AppState: ObservableObject {
    @Published var month = YearMonth.now()
    /// Refreshed each time the app becomes active, so the screens are right after midnight.
    @Published var today = LocalDate.today()
    @Published var status: String?
    @Published var syncing = false
    @Published var tab: Tab = .home
    @Published var planSection: PlanSection = .budgets
    @Published var showRecap = false
    @Published var showReport = false

    enum Tab: Hashable { case home, spending, plan, summary, settings }

    func previousMonth() { month = month.minusMonths(1) }
    func nextMonth() { if month < YearMonth.now() { month = month.plusMonths(1) } }
}

struct ContentView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @ObservedObject private var notifications = NotificationDelegate.shared

    var body: some View {
        TabView(selection: $state.tab) {
            HomeView().tabItem { Label("Home", systemImage: "house") }.tag(AppState.Tab.home)
            TransactionsView().tabItem { Label("Spending", systemImage: "list.bullet") }.tag(AppState.Tab.spending)
            PlanView().tabItem { Label("Plan", systemImage: "chart.bar") }.tag(AppState.Tab.plan)
            SummaryView().tabItem { Label("Summary", systemImage: "chart.pie") }.tag(AppState.Tab.summary)
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape") }.tag(AppState.Tab.settings)
        }
        .onAppear {
            let store = Store(context: context)
            store.ensureSeeded()
            store.runMigrations(settings: AppSettings.shared)
        }
        .fullScreenCover(isPresented: Binding(get: { !settings.setupDone }, set: { _ in })) { SetupView() }
        .sheet(isPresented: $state.showRecap) { RecapView() }
        // On its own view: two sheets on the same view clash.
        .background { Color.clear.sheet(isPresented: $state.showReport) { ReportView() } }
        // A notification was tapped.
        .onChange(of: notifications.open, initial: true) { _, open in
            guard let open else { return }
            state.month = YearMonth.now()
            switch open {
            case "budgets": state.planSection = .budgets; state.tab = .plan
            case "bills": state.planSection = .bills; state.tab = .plan
            case "credit": state.planSection = .credit; state.tab = .plan
            case "recap": state.tab = .home; state.showRecap = true
            default: state.tab = .home
            }
            notifications.open = nil
        }
    }
}
