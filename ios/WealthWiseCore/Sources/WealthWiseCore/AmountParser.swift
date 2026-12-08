import Foundation

public enum AmountParser {
    private static let cleanup = Rx(#"[^0-9.\-]"#)

    /// Parses "1,234.50", "LKR 1,234.50", "(12.00)", "-12" into minor units, or nil.
    public static func toMinor(_ raw: String) -> Int64? {
        var s = raw.trimmed()
        if s.isEmpty { return nil }
        var negative = false
        if s.hasPrefix("(") && s.hasSuffix(")") && s.count >= 2 {
            negative = true
            s = String(s.dropFirst().dropLast())
        }
        s = cleanup.replace(s, with: "")
        if s.hasPrefix("-") {
            negative.toggle()
            s.removeFirst()
        }
        if s.isEmpty || s.filter({ $0 == "." }).count > 1 || s.contains("-") || s == "." { return nil }
        guard var value = Decimal(string: s, locale: Locale(identifier: "en_US_POSIX")) else { return nil }
        var rounded = Decimal()
        NSDecimalRound(&rounded, &value, 2, .plain)
        let minorDecimal = rounded * 100
        let minor = NSDecimalNumber(decimal: minorDecimal).int64Value
        return negative ? -minor : minor
    }
}
