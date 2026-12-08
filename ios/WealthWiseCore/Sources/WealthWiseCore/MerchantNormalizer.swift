import Foundation

public enum MerchantNormalizer {
    private static let noise = Rx(#"\b(pvt|ltd|plc|private|limited|inc|llc)\b\.?"#, caseInsensitive: true)
    private static let spaces = Rx(#"\s+"#)
    private static let nonLetters = Rx("[^a-z]")

    /// "KEELLS SUPER - COLOMBO 03 PVT LTD" -> "Keells Super - Colombo 03"
    public static func clean(_ raw: String) -> String {
        var s = noise.replace(raw, with: " ").replacingOccurrences(of: "*", with: " ")
        s = spaces.replace(s, with: " ").trimmed().trimming("-,.").trimmed()
        if s.isEmpty { return raw.trimmed() }
        return s.split(separator: " ", omittingEmptySubsequences: false).map { w -> String in
            if w.contains(where: { $0.isNumber }) { return String(w) }
            let lower = w.lowercased()
            return lower.prefix(1).uppercased() + lower.dropFirst()
        }.joined(separator: " ")
    }

    /// Key used for merchant -> category rules.
    public static func key(_ merchant: String) -> String {
        nonLetters.replace(merchant.lowercased(), with: "")
    }
}
