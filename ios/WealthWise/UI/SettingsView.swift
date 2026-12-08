import AuthenticationServices
import SwiftData
import SwiftUI
import UniformTypeIdentifiers
import WealthWiseCore

struct SettingsView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var settings: AppSettings
    @Environment(\.modelContext) private var context
    @Environment(\.webAuthenticationSession) private var webAuth
    @State private var currencyText = ""
    @State private var newCategory = ""
    @State private var clientIdText = ""
    @State private var importing = false
    @State private var exporting = false
    @State private var backup = CsvDocument(text: "")
    @State private var connected = GmailAuth.isConnected

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("WealthWise reads your bank alerts and receipts with read-only access. Emails never leave your phone.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Text(settings.lastGmailSync.map { "Last sync: \($0.formatted(date: .abbreviated, time: .shortened))" } ?? "Not synced yet")
                        .font(.footnote)
                    HStack {
                        Button(connected ? "Sync now" : "Connect Gmail") { Task { await sync() } }
                            .buttonStyle(.borderedProminent)
                            .disabled(state.syncing)
                        if state.syncing { ProgressView().padding(.leading, 8) }
                    }
                    if let s = state.status { Text(s).font(.footnote) }
                    if connected {
                        Button("Disconnect Gmail", role: .destructive) {
                            GmailAuth.disconnect()
                            connected = false
                        }
                    }
                } header: { Text("Gmail") }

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
                    Text("Columns: date, amount, currency, merchant, category, source, message_id, description. Rows already imported are skipped.")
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
                    Text("Save the file in Files or iCloud Drive. Import it again with Choose CSV file if you ever reinstall the app.")
                }

                Section {
                    HStack {
                        TextField("AED", text: $currencyText)
                            .textInputAutocapitalization(.characters).autocorrectionDisabled()
                        Button("Save") { settings.setCurrency(currencyText) }
                    }
                } header: { Text("Currency") } footer: { Text("Used for totals, budgets and manual entries.") }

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
                currencyText = settings.currency
                clientIdText = settings.googleClientId
                connected = GmailAuth.isConnected
            }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.commaSeparatedText, .plainText, .text]) { result in
                importCsv(result)
            }
        }
    }

    @MainActor
    private func importCsv(_ result: Result<URL, Error>) {
        do {
            let url = try result.get()
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let data = try Data(contentsOf: url)
            let text = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
            let r = Store(context: context).importCsv(text, currency: settings.currency)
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
    private func sync() async {
        let clientId = clientIdText.trimmingCharacters(in: .whitespacesAndNewlines)
        if clientId != settings.googleClientId { settings.googleClientId = clientId }
        state.syncing = true
        defer {
            state.syncing = false
            connected = GmailAuth.isConnected
        }
        do {
            switch try await SyncService.run(context: context, settings: settings, webAuth: webAuth, onProgress: { state.status = $0 }) {
            case .done(let r):
                state.status = "Gmail sync done: \(r.added) new transactions from \(r.scanned) emails"
            case .needsSignIn:
                state.status = "Gmail sign-in expired. Tap Connect Gmail again."
            }
        } catch let e as ASWebAuthenticationSessionError where e.code == .canceledLogin {
            state.status = "Gmail access was not granted"
        } catch {
            state.status = "Gmail sync failed: \(error.localizedDescription)"
        }
    }

    @MainActor
    private func makeBackup() {
        let all = (try? context.fetch(FetchDescriptor<TxRecord>())) ?? []
        let rows = all.map {
            CsvExporter.Row(date: $0.date, amountMinor: $0.amountMinor, currency: $0.currency, merchant: $0.merchant,
                            category: $0.category, source: $0.sourceName, messageId: $0.externalId, description: $0.details)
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
