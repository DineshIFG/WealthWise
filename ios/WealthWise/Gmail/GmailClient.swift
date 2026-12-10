import Foundation
import WealthWiseCore

/// Minimal Gmail REST client (read-only).
struct GmailClient {
    let accessToken: String
    private static let base = "https://gmail.googleapis.com/gmail/v1/users/me"

    struct AuthExpired: LocalizedError {
        var errorDescription: String? { "Gmail sign-in expired. Tap Reconnect in Settings." }
    }

    struct ApiError: LocalizedError {
        let message: String
        var errorDescription: String? { message }
    }

    /// Lists message ids matching a Gmail search query, newest first.
    func listIds(query: String, max: Int = 500) async throws -> [String] {
        var ids: [String] = []
        var page: String?
        repeat {
            var c = URLComponents(string: "\(Self.base)/messages")!
            c.queryItems = [.init(name: "maxResults", value: "100"), .init(name: "q", value: query)]
            if let page { c.queryItems!.append(.init(name: "pageToken", value: page)) }
            let json = try await get(c.url!)
            for m in json["messages"] as? [[String: Any]] ?? [] {
                if let id = m["id"] as? String { ids.append(id) }
            }
            page = (json["nextPageToken"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        } while page != nil && ids.count < max
        return Array(ids.prefix(max))
    }

    /// The address of the inbox this token reads, e.g. "me@gmail.com".
    func profileEmail() async throws -> String {
        let json = try await get(URL(string: "\(Self.base)/profile")!)
        guard let email = json["emailAddress"] as? String else { throw ApiError(message: "Gmail did not return the address") }
        return email.lowercased()
    }

    func message(_ id: String) async throws -> EmailMessage {
        let enc = id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? id
        let json = try await get(URL(string: "\(Self.base)/messages/\(enc)?format=full")!)
        let payload = json["payload"] as? [String: Any] ?? [:]
        let headers = payload["headers"] as? [[String: Any]] ?? []
        func header(_ name: String) -> String {
            headers.first { ($0["name"] as? String)?.caseInsensitiveCompare(name) == .orderedSame }?["value"] as? String ?? ""
        }
        let millis = Double(json["internalDate"] as? String ?? "") ?? Date().timeIntervalSince1970 * 1000
        return EmailMessage(
            id: id,
            from: header("From"),
            subject: header("Subject"),
            body: Self.extractBody(payload),
            date: LocalDate.from(Date(timeIntervalSince1970: millis / 1000)),
            rfcMessageId: header("Message-ID").trimmingCharacters(in: .whitespaces).lowercased().nilIfBlank
        )
    }

    static func extractBody(_ payload: [String: Any]) -> String {
        if let t = findPart(payload, "text/plain") { return t }
        if let h = findPart(payload, "text/html") { return htmlToText(h) }
        return ""
    }

    private static func findPart(_ part: [String: Any], _ mime: String) -> String? {
        if part["mimeType"] as? String == mime,
           let data = (part["body"] as? [String: Any])?["data"] as? String, !data.isEmpty,
           let bytes = Data(base64URL: data) {
            return String(decoding: bytes, as: UTF8.self)
        }
        for p in part["parts"] as? [[String: Any]] ?? [] {
            if let found = findPart(p, mime) { return found }
        }
        return nil
    }

    static func htmlToText(_ html: String) -> String {
        func rx(_ s: String, _ p: String, _ with: String) -> String {
            s.replacingOccurrences(of: p, with: with, options: [.regularExpression, .caseInsensitive])
        }
        var s = rx(html, "<(script|style)[^>]*>[\\s\\S]*?</\\1>", " ")
        s = rx(s, "<br\\s*/?>|</(p|div|tr|li|h[1-6])>", "\n")
        s = rx(s, "</t[dh]>", " ")
        s = rx(s, "<[^>]+>", " ")
        for (a, b) in [("&nbsp;", " "), ("&amp;", "&"), ("&lt;", "<"), ("&gt;", ">"), ("&#39;", "'"), ("&quot;", "\"")] {
            s = s.replacingOccurrences(of: a, with: b)
        }
        s = rx(s, "[ \\t]+", " ")
        s = rx(s, "\\n\\s*\\n+", "\n")
        return s
    }

    private func get(_ url: URL) async throws -> [String: Any] {
        var req = URLRequest(url: url, timeoutInterval: 30)
        req.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code == 401 { throw AuthExpired() }
        guard (200..<300).contains(code) else {
            throw ApiError(message: "Gmail API error \(code): \(String(decoding: data.prefix(300), as: UTF8.self))")
        }
        return (try JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
    }
}

private extension String {
    var nilIfBlank: String? { isEmpty ? nil : self }
}
