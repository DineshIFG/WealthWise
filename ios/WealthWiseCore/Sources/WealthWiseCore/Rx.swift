import Foundation

/// Small wrapper around NSRegularExpression so the parsers read like the Kotlin version.
struct Rx: @unchecked Sendable {
    let re: NSRegularExpression

    init(_ pattern: String, caseInsensitive: Bool = false) {
        var opts: NSRegularExpression.Options = []
        if caseInsensitive { opts.insert(.caseInsensitive) }
        // swiftlint:disable:next force_try
        re = try! NSRegularExpression(pattern: pattern, options: opts)
    }

    struct Match {
        let groups: [String?]
        /// End of the whole match, as a String index.
        let end: String.Index

        func group(_ i: Int) -> String? { i < groups.count ? groups[i] : nil }
    }

    func contains(_ text: String) -> Bool {
        re.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }

    func find(_ text: String, from start: String.Index? = nil) -> Match? {
        let range = NSRange((start ?? text.startIndex)..., in: text)
        guard let m = re.firstMatch(in: text, range: range) else { return nil }
        return Rx.convert(m, text)
    }

    func findAll(_ text: String) -> [Match] {
        re.matches(in: text, range: NSRange(text.startIndex..., in: text)).map { Rx.convert($0, text) }
    }

    func replace(_ text: String, with template: String) -> String {
        re.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: template)
    }

    private static func convert(_ m: NSTextCheckingResult, _ text: String) -> Match {
        var groups: [String?] = []
        for i in 0..<m.numberOfRanges {
            let r = m.range(at: i)
            if r.location == NSNotFound { groups.append(nil); continue }
            groups.append(Range(r, in: text).map { String(text[$0]) })
        }
        return Match(groups: groups, end: Range(m.range, in: text)!.upperBound)
    }
}

extension String {
    func trimmed() -> String { trimmingCharacters(in: .whitespacesAndNewlines) }

    func trimming(_ chars: String) -> String { trimmingCharacters(in: CharacterSet(charactersIn: chars)) }

    func trimmingEnd(_ chars: String) -> String {
        var s = self
        while let last = s.last, chars.contains(last) { s.removeLast() }
        return s
    }

    var nilIfEmpty: String? { isEmpty ? nil : self }

    func substringBefore(_ sep: Character) -> String {
        if let i = firstIndex(of: sep) { return String(self[..<i]) }
        return self
    }

    func substringAfter(_ sep: Character) -> String {
        if let i = firstIndex(of: sep) { return String(self[index(after: i)...]) }
        return self
    }
}
