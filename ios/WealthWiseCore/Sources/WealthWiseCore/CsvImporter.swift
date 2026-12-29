import Foundation

/// Imports transactions from a CSV file.
///
/// Expected header (extra columns are ignored, order does not matter):
/// date,amount,currency,merchant,category,source,message_id,description
/// Optional: kind (SPEND / CASH_IN), wallet (BANK / CASH), email_account, purpose (PERSONAL / BUSINESS).
public enum CsvImporter {
    public struct Result: Sendable {
        public let transactions: [ParsedTransaction]
        public let errors: [String]
    }

    private static let aliases: [(String, [String])] = [
        ("date", ["date", "transaction_date", "txn_date", "posted_date"]),
        ("amount", ["amount", "amt", "value", "debit"]),
        ("currency", ["currency", "ccy"]),
        ("merchant", ["merchant", "payee", "vendor", "name"]),
        ("category", ["category"]),
        ("source", ["source", "bank", "sender", "account"]),
        ("message_id", ["message_id", "gmail_id", "gmail_message_id", "id"]),
        ("description", ["description", "subject", "notes", "memo"]),
        ("kind", ["kind", "type"]),
        ("wallet", ["wallet", "paid_with"]),
        ("email_account", ["email_account", "account_email", "synced_from"]),
        ("purpose", ["purpose"]),
    ]

    public static func parse(_ text: String, defaultCurrency: String = "AED") -> Result {
        var body = text
        if body.hasPrefix("\u{FEFF}") { body.removeFirst() }
        let rows = parseRows(body)
        guard let headerRow = rows.first else { return Result(transactions: [], errors: ["File is empty"]) }
        let header = headerRow.map { $0.trimmed().lowercased().replacingOccurrences(of: " ", with: "_") }
        var idx: [String: Int] = [:]
        for (key, names) in aliases {
            if let i = names.lazy.compactMap({ n in header.firstIndex(of: n) }).first { idx[key] = i }
        }
        guard idx["date"] != nil, idx["amount"] != nil else {
            return Result(transactions: [], errors: ["CSV needs at least 'date' and 'amount' columns"])
        }
        var out: [ParsedTransaction] = []
        var errors: [String] = []
        for (i, row) in rows.dropFirst().enumerated() {
            let line = i + 2
            if row.allSatisfy({ $0.trimmed().isEmpty }) { continue }
            func col(_ name: String) -> String? {
                guard let c = idx[name], c < row.count else { return nil }
                return row[c].trimmed().nilIfEmpty
            }
            guard let date = col("date").flatMap(parseDate), let amount = col("amount").flatMap(AmountParser.toMinor) else {
                errors.append("Line \(line): could not read date or amount")
                continue
            }
            out.append(ParsedTransaction(
                date: date,
                amount: Money(amount, col("currency").flatMap(Currencies.normalize) ?? defaultCurrency),
                merchant: col("merchant") ?? col("description") ?? "Unknown",
                category: col("category").map(Categorizer.currentName),
                source: .csv,
                sourceName: col("source"),
                externalId: col("message_id"),
                description: col("description"),
                kind: TxKind.parse(col("kind")),
                wallet: Wallet.parse(col("wallet")) ?? .bank,
                account: col("email_account"),
                purpose: Purpose.parse(col("purpose"))
            ))
        }
        return Result(transactions: out, errors: errors)
    }

    private static let isoRe = Rx(#"^(\d{4})-(\d{2})-(\d{2})$"#)
    private static let dmyRe = Rx(#"^(\d{1,2})[/-](\d{1,2})[/-](\d{4})$"#)
    private static let ymdSlashRe = Rx(#"^(\d{4})/(\d{1,2})/(\d{1,2})$"#)
    private static let dMonYRe = Rx(#"^(\d{1,2}) ([A-Za-z]{3}) (\d{4})$"#)
    static let monthNames = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]

    /// Accepts 2026-12-01, 1/12/2026, 1-12-2026, 2026/12/1 and 1 Dec 2026. Times after an ISO date are ignored.
    public static func parseDate(_ s: String) -> LocalDate? {
        var t = s.trimmed()
        if t.count > 10, Array(t)[4] == "-" { t = String(t.prefix(10)) }
        func n(_ m: Rx.Match, _ i: Int) -> Int { Int(m.group(i)!)! }
        if let m = isoRe.find(t) { return LocalDate.valid(n(m, 1), n(m, 2), n(m, 3)) }
        if let m = dmyRe.find(t) {
            // d/M/yyyy and d-M-yyyy, but not mixed separators.
            let seps = t.filter { $0 == "/" || $0 == "-" }
            guard Set(seps).count == 1 else { return nil }
            return LocalDate.valid(n(m, 3), n(m, 2), n(m, 1))
        }
        if let m = ymdSlashRe.find(t) { return LocalDate.valid(n(m, 1), n(m, 2), n(m, 3)) }
        if let m = dMonYRe.find(t), let mi = monthNames.firstIndex(of: m.group(2)!.lowercased()) {
            return LocalDate.valid(n(m, 3), mi + 1, n(m, 1))
        }
        return nil
    }

    /// Minimal RFC 4180 parser: quoted fields, escaped quotes, newlines inside quotes.
    static func parseRows(_ text: String) -> [[String]] {
        var rows: [[String]] = []
        var row: [String] = []
        var field = ""
        var inQuotes = false
        let chars = Array(text.unicodeScalars)
        var i = 0
        while i < chars.count {
            let c = chars[i]
            if inQuotes {
                if c == "\"" {
                    if i + 1 < chars.count && chars[i + 1] == "\"" {
                        field.unicodeScalars.append("\""); i += 1
                    } else { inQuotes = false }
                } else { field.unicodeScalars.append(c) }
            } else {
                switch c {
                case "\"": inQuotes = true
                case ",": row.append(field); field = ""
                case "\r": break
                case "\n": row.append(field); field = ""; rows.append(row); row = []
                default: field.unicodeScalars.append(c)
                }
            }
            i += 1
        }
        if !field.isEmpty || !row.isEmpty { row.append(field); rows.append(row) }
        return rows
    }
}
