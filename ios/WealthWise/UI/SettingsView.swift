import AuthenticationServices
import SwiftData
import SwiftUI
import UniformTypeIdentifiers
import UserNotifications
import WealthWiseCore

struct SettingsView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.webAuthenticationSession) private var webAuth
    @Query(sort: \EmailAccountRecord.addedAt) private var accounts: [EmailAccountRecord]
    @State private var newCategory = ""
    @State private var clientIdText = ""
    @State private var importing = false
    @State private var exporting = false
    @State private var backup = CsvDocument(text: "")
    @State private var removing: EmailAccountRecord?
    @State private var showRemove = false
    @State private var showCurrency = false
    @State private var currencyChoice = ""
    @State private var pendingCurrency: String?
    @State private var pendingCount = 0
    @State private var notificationStatus: UNAuthorizationStatus = .notDetermined
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if accounts.isEmpty {
                        Text("No inbox connected yet.").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(accounts) { a in accountRow(a) }
                    HStack {
                        Button(accounts.isEmpty ? "Connect Gmail" : "Add another inbox") { Task { await connect(loginHint: nil) } }
                            .buttonStyle(.borderedProminent)
                            .disabled(state.syncing)
                        if !accounts.isEmpty {
                            Button("Sync all") { Task { await syncAll() } }
                                .buttonStyle(.bordered)
                                .disabled(state.syncing)
                        }
                        if state.syncing { ProgressView().padding(.leading, 8) }
                    }
                    if let s = state.status { Text(s).font(.footnote) }
                } header: {
                    Text("Email accounts")
                } footer: {
                    Text("Connect every Gmail inbox your banks send alerts to. WealthWise reads them with read-only access, and emails never leave your phone. Only Gmail for now: forward alerts from Outlook, Yahoo or work email to a connected Gmail.")
                }

                Section {
                    TextField("123-abc.apps.googleusercontent.com", text: $clientIdText)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                        .font(.footnote.monospaced())
                        .onSubmit { settings.googleClientId = clientIdText.trimmingCharacters(in: .whitespacesAndNewlines) }
                    Button("Save client ID") {
                        settings.googleClientId = clientIdText.trimmingCharacters(in: .whitespacesAndNewlines)
                        state.status = "Client ID saved"
                    }
                } header: {
                    Text("Google iOS client ID")
                } footer: {
                    Text("From your own Google Cloud project: Credentials → OAuth client ID → iOS. See ios/README.md.")
                }

                Section {
                    Toggle("Notify me near and over my budgets", isOn: Binding(
                        get: { settings.budgetAlerts },
                        set: { on in
                            settings.budgetAlerts = on
                            guard on else { return }
                            Task {
                                if await BudgetNotifier.requestPermission() {
                                    await BudgetNotifier.check(context: context, settings: settings)
                                }
                                notificationStatus = await BudgetNotifier.status()
                            }
                        }
                    ))
                    if settings.budgetAlerts && notificationStatus == .denied {
                        Text("Notifications are off for WealthWise, so alerts can't be shown.")
                            .font(.footnote).foregroundStyle(Palette.danger)
                        Button("Open iPhone Settings") { openNotificationSettings() }
                    }
                } header: {
                    Text("Budget alerts")
                } footer: {
                    Text("A notification when a category reaches 80% of its monthly budget and again when it goes over, once each per month. Checked after each Gmail sync and each payment you add. With previews hidden, the lock screen only shows \"Budget alert\".")
                }

                ReminderSettings()
                IncomeSettings()

                Section {
                    Toggle("ATM withdrawals go to the cash wallet", isOn: Binding(
                        get: { settings.treatAtmAsCash },
                        set: { on in
                            settings.treatAtmAsCash = on
                            Store(context: context).applyAtmSetting(on)
                        }
                    ))
                } header: {
                    Text("Cash wallet")
                } footer: {
                    Text(settings.treatAtmAsCash
                         ? "A withdrawal moves money from the bank to cash and is not counted as spending. Add your cash payments with + on the Spending tab; they come out of the cash wallet, so nothing is counted twice. Changing this updates all ATM withdrawals; you can still change one when you edit it."
                         : "Withdrawals count as spending (category Cash withdrawal). Don't also add the cash payments by hand, or they count twice.")
                }

                Section {
                    CurrencyPicker(title: "Currency", selection: $currencyChoice)
                        .onChange(of: currencyChoice) { _, code in chooseCurrency(code) }
                } header: {
                    Text("Currency")
                } footer: {
                    Text("Totals, budgets and the cash wallet are shown in this currency. Transactions in other currencies are listed separately, not converted.")
                }

                Section {
                    Text("Columns: date, amount, currency, merchant, category, source, message_id, description (optional: kind, wallet, email_account, purpose). Rows already imported are skipped.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Button("Choose CSV file") { importing = true }
                } header: { Text("Import CSV") }

                Section {
                    Button("Export all transactions (CSV)") { makeBackup() }
                        // Kept on the button: two file sheets on the same view clash in SwiftUI.
                        .fileExporter(isPresented: $exporting, document: backup, contentType: .commaSeparatedText,
                                      defaultFilename: "wealthwise-backup-\(LocalDate.today().description)") { result in
                            switch result {
                            case .success: state.status = "Backup saved"
                            case .failure(let e): state.status = "Backup failed: \(e.localizedDescription)"
                            }
                        }
                } header: {
                    Text("Backup")
                } footer: {
                    Text("Save the file in Files or iCloud Drive. Import it again with Choose CSV file if you ever reinstall the app. Goals, bills, budgets and the credit book are not in this file yet.")
                }

                Section("Add a category") {
                    HStack {
                        TextField("Name", text: $newCategory)
                        Button("Add") {
                            Store(context: context).addCategory(newCategory)
                            newCategory = ""
                        }
                        .disabled(newCategory.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
            .navigationTitle("Settings")
            .onAppear {
                clientIdText = settings.googleClientId
                currencyChoice = settings.currency
            }
            .task(id: scenePhase) {
                // Re-read when coming back from iPhone Settings.
                notificationStatus = await BudgetNotifier.status()
                if notificationStatus == .authorized { await BudgetNotifier.check(context: context, settings: settings) }
            }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.commaSeparatedText, .plainText, .text]) { result in
                importCsv(result)
            }
            .confirmationDialog("Remove \(removing?.email ?? "")?", isPresented: $showRemove,
                                titleVisibility: .visible) {
                Button("Remove, keep its transactions") { remove(deleteTransactions: false) }
                Button("Remove and delete its transactions", role: .destructive) { remove(deleteTransactions: true) }
                Button("Cancel", role: .cancel) { removing = nil }
            } message: {
                Text("WealthWise stops reading this inbox.")
            }
            .confirmationDialog("Change currency to \(pendingCurrency ?? "")?", isPresented: $showCurrency,
                                titleVisibility: .visible) {
                Button("Keep them in \(settings.currency)") { applyCurrency(relabel: false) }
                Button("Mark them as \(pendingCurrency ?? "")") { applyCurrency(relabel: true) }
                Button("Cancel", role: .cancel) { cancelCurrency() }
            } message: {
                Text("You have \(pendingCount) transactions in \(settings.currency). Keep them (they show under other currencies), or mark them as \(pendingCurrency ?? "") if \(settings.currency) was set by mistake? Amounts are not converted.")
            }
        }
    }

    private func openNotificationSettings() {
        if let url = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(url) }
    }

    @ViewBuilder
    private func accountRow(_ a: EmailAccountRecord) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(a.email)
                if a.needsSignIn {
                    Text("Google needs you to sign in again").font(.caption).foregroundStyle(Palette.danger)
                } else {
                    Text(a.lastSync.map { "Last sync \($0.formatted(date: .abbreviated, time: .shortened))" } ?? "Not synced yet")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer()
            if a.needsSignIn {
                Button("Reconnect") { Task { await connect(loginHint: a.email) } }
                    .buttonStyle(.bordered).disabled(state.syncing)
            }
            Button(role: .destructive) { removing = a; showRemove = true } label: { Image(systemName: "trash") }
                .buttonStyle(.borderless)
                .accessibilityLabel("Remove \(a.email)")
        }
    }

    @MainActor
    private func connect(loginHint: String?) async {
        let clientId = clientIdText.trimmingCharacters(in: .whitespacesAndNewlines)
        if clientId != settings.googleClientId { settings.googleClientId = clientId }
        state.syncing = true
        defer { state.syncing = false }
        do {
            let r = try await SyncService.connect(context: context, settings: settings, webAuth: webAuth, loginHint: loginHint,
                                                  onProgress: { state.status = $0 })
            state.status = "\(r.email): \(r.result.added) new transactions from \(r.result.scanned) emails"
        } catch let e as ASWebAuthenticationSessionError where e.code == .canceledLogin {
            state.status = "Gmail access was not granted"
        } catch {
            state.status = "Gmail sync failed: \(error.localizedDescription)"
        }
    }

    @MainActor
    private func syncAll() async {
        state.syncing = true
        defer { state.syncing = false }
        let r = await SyncService.syncAll(context: context, settings: settings, minAge: 0, onProgress: { state.status = $0 })
        var parts = ["\(r.added) new transactions from \(r.synced.count) inbox\(r.synced.count == 1 ? "" : "es")"]
        if !r.needsSignIn.isEmpty { parts.append("sign in again: \(r.needsSignIn.joined(separator: ", "))") }
        if !r.failed.isEmpty { parts.append("failed: \(r.failed.joined(separator: ", "))") }
        state.status = parts.joined(separator: " · ")
    }

    private func remove(deleteTransactions: Bool) {
        guard let a = removing else { return }
        let email = a.email
        removing = nil
        Task { @MainActor in
            let n = await SyncService.remove(context: context, email: email, deleteTransactions: deleteTransactions)
            state.status = deleteTransactions ? "Removed \(email) and \(n) of its transactions" : "Removed \(email). Its transactions are kept."
        }
    }

    private func chooseCurrency(_ code: String) {
        guard code != settings.currency, !code.isEmpty else { return }
        let n = Store(context: context).count(inCurrency: settings.currency)
        if n == 0 {
            // Nothing recorded yet, so goals and bills set up so far move along.
            let old = settings.currency
            settings.setCurrency(code)
            Store(context: context).relabelCurrency(from: old, to: settings.currency)
        } else {
            pendingCount = n
            pendingCurrency = code
            // The currency list is still closing; iOS drops a dialog shown during that animation.
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(700))
                showCurrency = true
            }
        }
    }

    private func applyCurrency(relabel: Bool) {
        guard let code = pendingCurrency else { return }
        let old = settings.currency
        settings.setCurrency(code)
        if relabel { Store(context: context).relabelCurrency(from: old, to: settings.currency) }
        pendingCurrency = nil
        currencyChoice = settings.currency
        state.status = "Currency set to \(settings.currency)"
    }

    private func cancelCurrency() {
        pendingCurrency = nil
        currencyChoice = settings.currency
    }

    @MainActor
    private func importCsv(_ result: Result<URL, Error>) {
        do {
            let url = try result.get()
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let data = try Data(contentsOf: url)
            let text = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
            let r = Store(context: context).importCsv(text, currency: settings.currency, treatAtmAsCash: settings.treatAtmAsCash)
            var msg = "Imported \(r.added) transactions"
            if r.duplicates > 0 { msg += ", skipped \(r.duplicates) already in the app" }
            if !r.errors.isEmpty { msg += ". \(r.errors.count) lines could not be read" }
            state.status = msg
            if r.added > 0, let latest = (try? context.fetch(FetchDescriptor<TxRecord>()))?.map(\.yearMonth).max() {
                state.month = YearMonth(key: latest)
            }
        } catch {
            state.status = "Could not read file: \(error.localizedDescription)"
        }
    }

    @MainActor
    private func makeBackup() {
        let all = (try? context.fetch(FetchDescriptor<TxRecord>())) ?? []
        let rows = all.map {
            CsvExporter.Row(date: $0.date, amountMinor: $0.amountMinor, currency: $0.currency, merchant: $0.merchant,
                            category: $0.category, source: $0.sourceName, messageId: $0.externalId, description: $0.details,
                            kind: $0.txKind, wallet: $0.txWallet, account: $0.accountEmail, purpose: $0.txPurpose)
        }
        backup = CsvDocument(text: CsvExporter.csv(rows))
        exporting = true
    }
}

/// A CSV file for the Save to Files sheet.
struct CsvDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.commaSeparatedText] }
    var text: String

    init(text: String) { self.text = text }

    init(configuration: ReadConfiguration) throws {
        text = configuration.file.regularFileContents.map { String(decoding: $0, as: UTF8.self) } ?? ""
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(text.utf8))
    }
}
