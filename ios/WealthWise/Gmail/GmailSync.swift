import Foundation
import WealthWiseCore

/// Pulls new transaction emails from one connected inbox, parses them, and stores the transactions
/// tagged with that inbox.
@MainActor
struct GmailSync {
    let store: Store
    let settings: AppSettings

    struct Result { let scanned: Int; let added: Int; let skipped: Int }

    func run(account: EmailAccountRecord, accessToken: String, onProgress: (String) -> Void) async throws -> Result {
        let client = GmailClient(accessToken: accessToken)
        let email = account.email
        // First sync (or the first after the parsers learned new emails) looks back 6 months;
        // later syncs overlap by 2 days to catch late emails.
        let rescan = settings.parserVersion(email) < EmailParsers.parserVersion
        let since: LocalDate = (rescan ? nil : account.lastSync.map { LocalDate.from($0).plusDays(-2) }) ?? LocalDate.today().minusMonths(6)
        let after = String(format: "%04d/%02d/%02d", since.year, since.month, since.day)
        let query = "\(EmailParsers.gmailQuery) after:\(after)"

        onProgress("Searching \(email)…")
        let ids = try await client.listIds(query: query)
        let known = store.knownExternalIds()
        var parsed: [ParsedTransaction] = []
        var skipped = 0
        for (i, id) in ids.enumerated() {
            if known.contains(id) { skipped += 1; continue }
            onProgress("\(email): reading email \(i + 1) of \(ids.count)")
            let msg = try await client.message(id)
            if var tx = EmailParsers.parse(msg) {
                tx.account = email
                tx.fingerprint = msg.rfcMessageId
                parsed.append(tx)
            } else {
                skipped += 1
            }
        }
        let r = store.importParsed(parsed, treatAtmAsCash: settings.treatAtmAsCash)
        account.lastSync = Date()
        account.needsSignIn = false
        try? store.context.save()
        settings.setParserVersion(email, EmailParsers.parserVersion)
        return Result(scanned: ids.count, added: r.added, skipped: skipped + r.duplicates)
    }
}
