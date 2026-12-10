import AuthenticationServices
import CryptoKit
import Foundation
import SwiftUI

/// Google OAuth for an "iOS" client (no client secret), with PKCE.
///
/// The sign-in page opens in a Safari sheet. Google sends the user back to
/// `com.googleusercontent.apps.<id>:/oauth2redirect`, the reversed client ID.
/// Each connected inbox has its own refresh token in the Keychain, so later syncs need no sign-in
/// until Google expires it (about every 7 days while the Cloud project is in Testing).
enum GmailAuth {
    static let scope = "https://www.googleapis.com/auth/gmail.readonly"
    /// Keychain key of the single-account version (no address was stored then).
    static let legacyRefreshKey = "refreshToken"

    static func refreshKey(for email: String) -> String { "refreshToken:\(email.lowercased())" }

    enum AuthError: LocalizedError {
        case missingClientId, badClientId, noCode, tokenFailed(String), needsSignIn
        var errorDescription: String? {
            switch self {
            case .missingClientId: return "Add your Google iOS client ID in Settings first."
            case .badClientId: return "The client ID should end with .apps.googleusercontent.com"
            case .noCode: return "Google did not return a sign-in code."
            case .tokenFailed(let m): return "Google sign-in failed: \(m)"
            case .needsSignIn: return "Gmail sign-in expired. Tap Reconnect in Settings."
            }
        }
    }

    /// Tokens from a finished sign-in. The caller learns the address from the Gmail profile.
    struct Tokens {
        let access: String
        let refresh: String?
    }

    static func hasToken(_ email: String) -> Bool { Keychain.get(refreshKey(for: email)) != nil }

    static func saveRefresh(_ token: String?, for email: String) { Keychain.set(token, for: refreshKey(for: email)) }

    /// Forgets the inbox on this phone and asks Google to remove WealthWise's access (best effort).
    static func disconnect(_ email: String) async {
        let key = refreshKey(for: email)
        if let refresh = Keychain.get(key) { await revoke(refresh) }
        Keychain.set(nil, for: key)
    }

    static func revoke(_ token: String) async {
        var c = URLComponents(string: "https://oauth2.googleapis.com/revoke")!
        c.queryItems = [.init(name: "token", value: token)]
        var req = URLRequest(url: c.url!, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        _ = try? await URLSession.shared.data(for: req)
    }

    /// "123-abc.apps.googleusercontent.com" -> "com.googleusercontent.apps.123-abc"
    static func redirectScheme(for clientId: String) throws -> String {
        let suffix = ".apps.googleusercontent.com"
        let id = clientId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !id.isEmpty else { throw AuthError.missingClientId }
        guard id.hasSuffix(suffix) else { throw AuthError.badClientId }
        return "com.googleusercontent.apps." + String(id.dropLast(suffix.count))
    }

    /// A fresh access token from the inbox's saved refresh token, or nil when the user must sign in again.
    static func accessToken(for email: String, clientId: String) async throws -> String? {
        try await accessTokenFromRefresh(key: refreshKey(for: email), clientId: clientId)
    }

    static func accessTokenFromRefresh(key: String, clientId: String) async throws -> String? {
        guard let refresh = Keychain.get(key) else { return nil }
        do {
            let json = try await tokenRequest([
                "client_id": clientId,
                "refresh_token": refresh,
                "grant_type": "refresh_token",
            ])
            return json["access_token"] as? String
        } catch AuthError.tokenFailed(let m) where m.contains("invalid_grant") {
            Keychain.set(nil, for: key)
            return nil
        }
    }

    /// Full sign-in: opens Google's page, then swaps the code for tokens.
    /// `loginHint` pre-selects the account when reconnecting an inbox; without it Google shows the account chooser.
    @MainActor
    static func signIn(clientId rawId: String, session: WebAuthenticationSession, loginHint: String? = nil) async throws -> Tokens {
        let clientId = rawId.trimmingCharacters(in: .whitespacesAndNewlines)
        let scheme = try redirectScheme(for: clientId)
        let redirect = "\(scheme):/oauth2redirect"
        let verifier = randomVerifier()
        let challenge = Data(SHA256.hash(data: Data(verifier.utf8))).base64URL

        var c = URLComponents(string: "https://accounts.google.com/o/oauth2/v2/auth")!
        c.queryItems = [
            .init(name: "client_id", value: clientId),
            .init(name: "redirect_uri", value: redirect),
            .init(name: "response_type", value: "code"),
            .init(name: "scope", value: scope),
            .init(name: "code_challenge", value: challenge),
            .init(name: "code_challenge_method", value: "S256"),
            // Always show the account chooser, so a second inbox can be picked, and consent, so Google returns a refresh token.
            .init(name: "prompt", value: "select_account consent"),
        ]
        if let loginHint { c.queryItems!.append(.init(name: "login_hint", value: loginHint)) }
        let callback = try await session.authenticate(using: c.url!, callbackURLScheme: scheme)
        guard let code = URLComponents(url: callback, resolvingAgainstBaseURL: false)?
            .queryItems?.first(where: { $0.name == "code" })?.value else {
            let err = URLComponents(url: callback, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "error" })?.value
            throw err.map { AuthError.tokenFailed($0) } ?? AuthError.noCode
        }
        let json = try await tokenRequest([
            "client_id": clientId,
            "code": code,
            "code_verifier": verifier,
            "redirect_uri": redirect,
            "grant_type": "authorization_code",
        ])
        guard let access = json["access_token"] as? String else { throw AuthError.tokenFailed("no access token") }
        return Tokens(access: access, refresh: json["refresh_token"] as? String)
    }

    private static func tokenRequest(_ form: [String: String]) async throws -> [String: Any] {
        var req = URLRequest(url: URL(string: "https://oauth2.googleapis.com/token")!)
        req.httpMethod = "POST"
        req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        req.httpBody = form.map { k, v in "\(k)=\(v.addingPercentEncoding(withAllowedCharacters: allowed) ?? v)" }
            .joined(separator: "&").data(using: .utf8)
        let (data, resp) = try await URLSession.shared.data(for: req)
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            let msg = (json["error"] as? String).map { e in [e, json["error_description"] as? String].compactMap { $0 }.joined(separator: ": ") }
            throw AuthError.tokenFailed(msg ?? String(data: data, encoding: .utf8)?.prefix(200).description ?? "unknown error")
        }
        return json
    }

    private static func randomVerifier() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes).base64URL
    }
}

extension Data {
    var base64URL: String {
        base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    init?(base64URL s: String) {
        var b = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while b.count % 4 != 0 { b += "=" }
        self.init(base64Encoded: b)
    }
}
