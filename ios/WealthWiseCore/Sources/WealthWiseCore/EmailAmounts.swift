import Foundation

/// Finds the first amount with a currency in an email, for banks in any country:
/// "LKR 2,450.00", "$12.99", "Rs. 500", "1.234,50 €", "50.000 VND". Mirrors EmailAmounts.kt: change both.
public enum EmailAmounts {
    private static let number =
        #"(?:[0-9]{1,3}(?:,[0-9]{2,3})+(?:\.[0-9]{1,3})?|[0-9]{1,3}(?:\.[0-9]{3})+(?:,[0-9]{1,2})?|"# +
        #"[0-9]{1,3}(?:[ \u00A0\u202F][0-9]{3})+[.,][0-9]{2}|[0-9]+(?:[.,][0-9]{1,3})?)(?![0-9])"#

    /// Codes that are also English words ("ALL 5 items", "TOP 10"): only read as money when it is the app currency.
    private static let wordCodes: Set<String> = ["ALL", "TOP", "TRY", "CUP", "MOP", "BAM", "GEL", "SOS", "PEN", "MAD"]

    /// Codes accepted in any letter case. The rest must be in capitals.
    private static let anyCase = "(?i:AED|LKR|USD|EUR|GBP|INR)"

    private static let signs =
        #"US\$|AU\$|CA\$|NZ\$|HK\$|A\$|C\$|S\$|R\$|\$|€|£|₹|¥|₩|₱|฿|₫|₦|₺|₨|(?i:Rs)|RM|Rp|KSh"#

    private static let fixedSigns: [String: String] = [
        "US$": "USD", "A$": "AUD", "AU$": "AUD", "C$": "CAD", "CA$": "CAD", "NZ$": "NZD", "HK$": "HKD",
        "S$": "SGD", "R$": "BRL", "€": "EUR", "£": "GBP", "₹": "INR", "₩": "KRW", "₱": "PHP",
        "฿": "THB", "₫": "VND", "₦": "NGN", "₺": "TRY", "RM": "MYR", "RP": "IDR", "KSH": "KES",
    ]

    /// Countries that write their own currency as a plain "$" or "Rs".
    private static let dollarSign: Set<String> = [
        "USD", "AUD", "CAD", "NZD", "SGD", "HKD", "TWD", "MXN", "ARS", "CLP", "COP", "UYU", "BBD", "BSD", "BZD", "BMD",
        "BND", "FJD", "GYD", "JMD", "KYD", "LRD", "NAD", "SBD", "SRD", "TTD", "XCD",
    ]
    private static let rupeeSign: Set<String> = ["LKR", "INR", "PKR", "NPR", "MUR", "SCR"]

    private static let cache = RxCache()

    private static func pattern(_ appCurrency: String) -> String {
        let codes = Currencies.all.map(\.code).filter { !wordCodes.contains($0) || $0 == appCurrency }.joined(separator: "|")
        let unit = "\(anyCase)|\(codes)|\(signs)"
        let before = [#"(?<![A-Za-z])("#, unit, #")\.?\s?("#, number, ")"].joined()
        let after = ["(?<![0-9.,])(", number, #")\s?("#, unit, ")(?![A-Za-z$])"].joined()
        return before + "|" + after
    }

    /// The first amount in `text`, or nil.
    public static func first(_ text: String, appCurrency: String) -> Money? {
        guard let m = cache.get(appCurrency, make: { Rx(pattern(appCurrency)) }).find(text) else { return nil }
        guard let unit = m.group(1) ?? m.group(4), let digits = m.group(2) ?? m.group(3) else { return nil }
        let currency = currencyOf(unit, appCurrency)
        guard let minor = AmountParser.toMinor(digits, dotThousands: !Currencies.usesThreeDecimals(currency)) else { return nil }
        return Money(minor, currency)
    }

    private static func currencyOf(_ unit: String, _ appCurrency: String) -> String {
        let u = unit.uppercased()
        switch u {
        case "$": return dollarSign.contains(appCurrency) ? appCurrency : "USD"
        case "RS", "₨": return rupeeSign.contains(appCurrency) ? appCurrency : "LKR"
        case "¥": return appCurrency == "CNY" ? "CNY" : "JPY"
        default: return fixedSigns[u] ?? u
        }
    }
}

/// Keeps the compiled pattern per app currency.
private final class RxCache: @unchecked Sendable {
    private let lock = NSLock()
    private var items: [String: Rx] = [:]

    func get(_ key: String, make: () -> Rx) -> Rx {
        lock.lock()
        defer { lock.unlock() }
        if let hit = items[key] { return hit }
        let made = make()
        items[key] = made
        return made
    }
}
