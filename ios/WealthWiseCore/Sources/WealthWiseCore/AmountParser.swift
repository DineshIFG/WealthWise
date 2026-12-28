import Foundation

public enum AmountParser {
    private static let cleanup = Rx(#"[^0-9.,\-]"#)

    /// Parses "1,234.50", "LKR 1,234.50", "1.234,50", "12,50", "(12.00)", "-12" into minor units, or nil.
    ///
    /// When both separators appear, the last one is the decimal point. A single comma followed by one or
    /// two digits is a decimal comma. A dot is a decimal point, unless `dotThousands` is on and it is
    /// followed by exactly three digits ("IDR 50.000").
    public static func toMinor(_ raw: String) -> Int64? { toMinor(raw, dotThousands: false) }

    public static func toMinor(_ raw: String, dotThousands: Bool) -> Int64? {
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
        guard let plain = withDecimalPoint(s, dotThousands: dotThousands) else { return nil }
        s = plain
        if !s.contains(where: \.isNumber) || s.contains("-") { return nil }
        guard var value = Decimal(string: s, locale: Locale(identifier: "en_US_POSIX")) else { return nil }
        if value > Decimal(90_000_000_000_000) { return nil }
        var rounded = Decimal()
        NSDecimalRound(&rounded, &value, 2, .plain)
        let minorDecimal = rounded * 100
        let minor = NSDecimalNumber(decimal: minorDecimal).int64Value
        return negative ? -minor : minor
    }

    /// Minor units as the user would type them: 150050 -> "1500.50", 150000 -> "1500".
    public static func toInput(_ minor: Int64) -> String {
        let a = abs(minor)
        let body = a % 100 == 0 ? "\(a / 100)" : "\(a / 100)." + (a % 100 < 10 ? "0" : "") + "\(a % 100)"
        return minor < 0 ? "-" + body : body
    }

    /// Removes thousands separators and makes the decimal separator a dot. Nil when it is not a number.
    private static func withDecimalPoint(_ s: String, dotThousands: Bool) -> String? {
        let noDots = s.replacingOccurrences(of: ".", with: "")
        let noCommas = s.replacingOccurrences(of: ",", with: "")
        let commaAsPoint = noDots.replacingOccurrences(of: ",", with: ".")
        let out: String
        if let comma = s.lastIndex(of: ","), let dot = s.lastIndex(of: ".") {
            out = comma > dot ? commaAsPoint : noCommas
        } else if let comma = s.firstIndex(of: ",") {
            let after = s.distance(from: comma, to: s.endIndex) - 1
            let single = s.lastIndex(of: ",") == comma
            out = single && (1...2).contains(after) ? commaAsPoint : noCommas
        } else if dotThousands, s.contains("."),
                  s.split(separator: ".", omittingEmptySubsequences: false).dropFirst().allSatisfy({ $0.count == 3 }) {
            out = noDots
        } else {
            out = s
        }
        return out.filter { $0 == "." }.count <= 1 ? out : nil
    }
}
