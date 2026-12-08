import AuthenticationServices
import Foundation
import SwiftData
import SwiftUI

/// Runs a Gmail sync, either from the Settings button (may show Google sign-in)
/// or automatically (app opened, background refresh), which never shows sign-in.
@MainActor
enum SyncService {
    static let backgroundTaskId = "app.wealthwise.sync"
    /// Automatic syncs are skipped if the last one was this recent.
    static let autoInterval: TimeInterval = 15 * 60

    enum Outcome {
        case done(GmailSync.Result)
        /// No saved sign-in (or it expired): the user has to tap Connect Gmail.
        case needsSignIn
    }

    /// Silent sync. Returns nil when there is nothing to do (not connected, or synced recently).
    static func autoSync(context: ModelContext, settings: AppSettings, onProgress: (String) -> Void = { _ in }) async -> String? {
        guard GmailAuth.isConnected, !settings.googleClientId.isEmpty else { return nil }
        if let last = settings.lastGmailSync, Date().timeIntervalSince(last) < autoInterval { return nil }
        do {
            switch try await run(context: context, settings: settings, webAuth: nil, onProgress: onProgress) {
            case .done(let r): return r.added > 0 ? "Auto sync: \(r.added) new transactions" : nil
            case .needsSignIn: return "Gmail sign-in expired. Tap Connect Gmail in Settings."
            }
        } catch {
            return nil // stay quiet; the next open or Sync now will try again
        }
    }

    /// With `webAuth`, opens Google sign-in when there is no saved sign-in.
    static func run(context: ModelContext, settings: AppSettings, webAuth: WebAuthenticationSession?,
                    onProgress: (String) -> Void) async throws -> Outcome {
        let clientId = settings.googleClientId
        var token = try await GmailAuth.accessTokenFromRefresh(clientId: clientId)
        if token == nil {
            guard let webAuth else { return .needsSignIn }
            onProgress("Opening Google sign-in…")
            token = try await GmailAuth.signIn(clientId: clientId, session: webAuth)
        }
        let sync = GmailSync(store: Store(context: context), settings: settings)
        do {
            return .done(try await sync.run(accessToken: token!, onProgress: onProgress))
        } catch is GmailClient.AuthExpired {
            GmailAuth.disconnect()
            return .needsSignIn
        }
    }
}
