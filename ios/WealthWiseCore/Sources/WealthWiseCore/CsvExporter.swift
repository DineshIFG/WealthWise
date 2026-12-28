import Foundation

/// Writes transactions in the same CSV format that `CsvImporter` reads, so an export is a full backup.
/// The last four columns (kind, wallet, email_account, purpose) came with the cash wallet, multiple inboxes and business mode;
/// older app versions ignore them.
public enum CsvExporter {
    public static let header = "date,amount,currency,merchant,category,source,message_id,description,kind,wallet,email_account,purpose"

    public struct Row: Sendable {
        public let date: LocalDate
        public let amountMinor: Int64
        public let currency: String
        public let merchant: String
        public let category: String
        public let source: String?
        public let messageId: String?
        public let description: String?
        public let kind: TxKind
        public let wallet: Wallet
        public let account: String?
        public let purpose: Purpose

        public init(date: LocalDate, amountMinor: Int64, currency: String, merchant: String, category: String,
                    source: String?, messageId: String?, description: String?,
                    kind: TxKind = .spend, wallet: Wallet = .bank, account: String? = nil,
                    purpose: Purpose = .personal) {
            self.purpose = purpose
            self.kind = kind
            self.wallet = wallet
            self.account = account
            self.date = date
            self.amountMinor = amountMinor
            self.currency = currency
            self.merchant = merchant
            self.category = category
            self.source = source
            self.messageId = messageId
            self.description = description
        }
    }

    public static func csv(_ rows: [Row]) -> String {
        var out = header + "\n"
        for r in rows.sorted(by: { $0.date < $1.date }) {
            let fields = [
                r.date.description, amount(r.amountMinor), r.currency, r.merchant, r.category,
                r.source ?? "", r.messageId ?? "", r.description ?? "",
                r.kind.rawValue, r.wallet.rawValue, r.account ?? "", r.purpose.rawValue,
            ]
            out += fields.map(escape).joined(separator: ",") + "\n"
        }
        return out
    }

    /// 171740 -> "1717.40", -5 -> "-0.05"
    static func amount(_ minor: Int64) -> String {
        let sign = minor < 0 ? "-" : ""
        let abs = minor.magnitude
        return "\(sign)\(abs / 100).\(String(format: "%02d", Int(abs % 100)))"
    }

    static func escape(_ field: String) -> String {
        guard field.contains(where: { $0 == "," || $0 == "\"" || $0 == "\n" || $0 == "\r" }) else { return field }
        return "\"" + field.replacingOccurrences(of: "\"", with: "\"\"") + "\""
    }
}
