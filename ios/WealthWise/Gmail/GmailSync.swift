import Foundation
import WealthWiseCore

/// Pulls new transaction emails from Gmail, parses them, and stores the transactions.
@MainActor
struct GmailSync {
    let store: Store
    let settings: AppSettings

    struct Result { let scanned: Int; let added: Int; let skipped: Int }

    func run(accessToken: String, onProgress: (String) -> Void) async throws -> Result {
        let client = GmailClient(accessToken: accessToken)
        // First sync (or the first after the parsers learned new emails) looks back 6 months;
        // later syncs overlap by 2 days to catch late emails.
        let rescan = settings.parserVersion < EmailParsers.parserVersion
        let since: LocalDate = (rescan ? nil : settings.lastGmailSync.map { LocalDate.from($0).plusDays(-2) }) ?? LocalDate.today().minusMonths(6)
        let after = String(format: "%04d/%02d/%02d", since.year, since.month, since.day)
        let query = "\(EmailParsers.gmailQuery) after:\(after)"

        onProgress("Searching Gmail…")
        let ids = try await client.listIds(query: query)
        let known = store.knownExternalIds()
        var parsed: [ParsedTransaction] = []
        var skipped = 0
        for (i, id) in ids.enumerated() {
            if known.contains(id) { skipped += 1; continue }
            onProgress("Reading email \(i + 1) of \(ids.count)")
            let email = try await client.message(id)
            if let tx = EmailParsers.parse(email) { parsed.append(tx) } else { skipped += 1 }
        }
        let r = store.importParsed(parsed)
        settings.lastGmailSync = Date()
        settings.parserVersion = EmailParsers.parserVersion
        return Result(scanned: ids.count, added: r.added, skipped: skipped + r.duplicates)
    }
}
