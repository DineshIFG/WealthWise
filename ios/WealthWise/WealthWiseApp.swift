import SwiftData
import SwiftUI
import WealthWiseCore

@main
struct WealthWiseApp: App {
    @StateObject private var settings = AppSettings.shared
    @StateObject private var state = AppState()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(settings)
                .environmentObject(state)
                .tint(Palette.teal)
        }
        .modelContainer(for: [TxRecord.self, CategoryRecord.self, BudgetRecord.self, MerchantRule.self])
    }
}

/// Screen-independent state: the selected month and the status line.
@MainActor
final class AppState: ObservableObject {
    @Published var month = YearMonth.now()
    @Published var status: String?
    @Published var syncing = false
    @Published var tab: Tab = .home

    enum Tab: Hashable { case home, spending, budgets, summary, settings }

    func previousMonth() { month = month.minusMonths(1) }
    func nextMonth() { if month < YearMonth.now() { month = month.plusMonths(1) } }
}

struct ContentView: View {
    @EnvironmentObject private var state: AppState
    @Environment(\.modelContext) private var context

    var body: some View {
        TabView(selection: $state.tab) {
            HomeView().tabItem { Label("Home", systemImage: "house") }.tag(AppState.Tab.home)
            TransactionsView().tabItem { Label("Spending", systemImage: "list.bullet") }.tag(AppState.Tab.spending)
            BudgetsView().tabItem { Label("Budgets", systemImage: "chart.bar") }.tag(AppState.Tab.budgets)
            SummaryView().tabItem { Label("Summary", systemImage: "chart.pie") }.tag(AppState.Tab.summary)
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape") }.tag(AppState.Tab.settings)
        }
        .onAppear { Store(context: context).ensureSeeded() }
    }
}
