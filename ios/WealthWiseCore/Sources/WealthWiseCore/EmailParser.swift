import Foundation

/// A Gmail message reduced to what the parsers need.
public struct EmailMessage: Hashable, Sendable {
    public let id: String
    public let from: String
    public let subject: String
    public let body: String
    public let date: LocalDate
    /// RFC 822 Message-ID header; the same email delivered to two inboxes has the same one.
    public let rfcMessageId: String?

    public init(id: String, from: String, subject: String, body: String, date: LocalDate, rfcMessageId: String? = nil) {
        self.rfcMessageId = rfcMessageId
        self.id = id
        self.from = from
        self.subject = subject
        self.body = body
        self.date = date
    }
}

/// One parser per bank or receipt sender. Return nil when the email is not a transaction.
public protocol EmailTransactionParser: Sendable {
    func matches(_ email: EmailMessage) -> Bool
    func parse(_ email: EmailMessage) -> ParsedTransaction?
}

/// Generic parser for card / bank alerts and receipts, e.g.
/// "Your card ending 1234 was used for LKR 2,450.00 at KEELLS SUPER on 04/12/2026".
/// Bank-specific parsers go in front of it in `EmailParsers.all`.
public struct GenericAlertParser: EmailTransactionParser {
    private static let amountRe = Rx(
        #"\b(AED|LKR|Rs\.?|USD|US\$|\$|EUR|GBP|INR)\s?([0-9][0-9,]*(?:\.[0-9]{1,2})?)"#, caseInsensitive: true)
    private static let merchantRe = Rx(
        #"\b(?:at|to|@|merchant[:\s]+|from merchant)\s+([A-Z0-9][A-Za-z0-9&'.\- ]{1,40}?)(?=\s+(?:on|for|using|via|with|at)\b|[.,;\n]|$)"#,
        caseInsensitive: true)
    private static let spendWords = Rx(
        #"\b(debited|debit|spent|purchase|paid|payment|used|charged|withdrawn|withdrawal|transaction|receipt|order)\b"#,
        caseInsensitive: true)
    private static let creditWords = Rx(#"\b(credited|refund|refunded|reversal|reversed|deposit(ed)?)\b"#, caseInsensitive: true)
    private static let atmRe = Rx(#"\bATM\b|cash withdrawal"#, caseInsensitive: true)
    private static let ignoreWords = Rx(
        #"\b(otp|one[- ]time password|statement is ready|declined|failed|unsuccessful|promo|offer)\b"#, caseInsensitive: true)

    public init() {}

    public func matches(_ email: EmailMessage) -> Bool { true }

    public func parse(_ email: EmailMessage) -> ParsedTransaction? {
        let text = "\(email.subject)\n\(email.body)"
        if Self.ignoreWords.contains(text) { return nil }
        let isCredit = Self.creditWords.contains(text)
        if !isCredit && !Self.spendWords.contains(text) { return nil }
        guard let m = Self.amountRe.find(text), let minor = AmountParser.toMinor(m.group(2) ?? ""), minor != 0 else { return nil }
        let currency = Self.normalizeCurrency(m.group(1) ?? "")
        let merchant = Self.merchantRe.find(text)?.group(1)?.trimmed().trimmingEnd(".") ?? Self.senderName(email.from)
        let atm = !isCredit && Self.atmRe.contains(text) && text.range(of: "withdr", options: .caseInsensitive) != nil
        return ParsedTransaction(
            date: email.date,
            amount: Money(isCredit ? -minor : minor, currency),
            merchant: atm ? "ATM withdrawal" : MerchantNormalizer.clean(merchant),
            category: atm ? CashRules.cashWithdrawal : nil,
            source: .gmail,
            sourceName: Self.senderName(email.from),
            externalId: email.id,
            description: String(email.subject.prefix(200))
        )
    }

    private static func normalizeCurrency(_ raw: String) -> String {
        switch raw.uppercased().trimmingEnd(".") {
        case "RS", "LKR": return "LKR"
        case "$", "US$", "USD": return "USD"
        default: return raw.uppercased()
        }
    }

    static func senderName(_ from: String) -> String {
        let name = from.substringBefore("<").trimmed().trimming("\"")
        return name.isEmpty ? from.substringAfter("@").substringBefore(">") : name
    }
}

public enum EmailParsers {
    /// Order matters: the first parser that matches decides.
    public static let all: [EmailTransactionParser] = [EmiratesNbdParser(), DreamDubaiParser(), GenericAlertParser()]

    /// The first parser whose `matches` is true decides; it may return nil to skip the email.
    public static func parse(_ email: EmailMessage) -> ParsedTransaction? {
        all.first(where: { $0.matches(email) })?.parse(email)
    }

    /// Bump when parsers learn to read emails they used to skip. The app then looks back 6 months
    /// again on the next sync, so older emails are read with the new rules (duplicates are ignored).
    public static let parserVersion = 2

    /// Gmail search query for likely transaction emails (same as the Android app).
    public static let gmailQuery =
        "(from:emiratesnbd.com OR from:dreamdubai.com OR debited OR \"transaction alert\" OR receipt OR \"order confirmation\") -from:statement@emiratesnbd.com -otp -category:promotions"
}
