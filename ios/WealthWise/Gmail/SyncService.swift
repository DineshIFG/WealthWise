import AuthenticationServices
import Foundation
import SwiftData
import SwiftUI

/// Syncs the connected Gmail inboxes: automatically (app opened, background refresh, "Sync all"),
/// which never shows sign-in, or when the user connects / reconnects an inbox, which opens Google sign-in.
@MainActor
enum SyncService {
    static let backgroundTaskId = "app.wealthwise.sync"
    /// Automatic syncs skip inboxes synced this recently.
    static let autoInterval: TimeInterval = 15 * 60

    struct AllResult {
        var added = 0
        var synced: [String] = []
        /// Inboxes where Google needs the user to sign in again.
        var needsSignIn: [String] = []
        /// Inboxes that failed for another reason (offline, Google error).
        var failed: [String] = []
    }

    /// Syncs every inbox not synced within `minAge`, without any sign-in screen.
    static func syncAll(context: ModelContext, settings: AppSettings, minAge: TimeInterval,
                        onProgress: (String) -> Void = { _ in }) async -> AllResult {
        let store = Store(context: context)
        var out = AllResult()
        let clientId = settings.googleClientId
        guard !clientId.isEmpty else { return out }
        await migrateLegacyAccount(store: store, settings: settings)
        for account in store.accounts() {
            if let last = account.lastSync, Date().timeIntervalSince(last) < minAge { continue }
            let email = account.email
            do {
                guard let token = try await GmailAuth.accessToken(for: email, clientId: clientId) else {
                    account.needsSignIn = true
                    out.needsSignIn.append(email)
                    continue
                }
                let r = try await GmailSync(store: store, settings: settings).run(account: account, accessToken: token, onProgress: onProgress)
                out.added += r.added
                out.synced.append(email)
            } catch is GmailClient.AuthExpired {
                account.needsSignIn = true
                out.needsSignIn.append(email)
            } catch {
                out.failed.append(email)
            }
        }
        try? context.save()
        // New spending may have pushed a category to 80% / 100% of its budget.
        if out.added > 0 { await BudgetNotifier.check(context: context, settings: settings) }
        return out
    }

    /// Quiet sync for app open / background. Returns a status line only when there is news.
    static func autoSync(context: ModelContext, settings: AppSettings) async -> String? {
        let r = await syncAll(context: context, settings: settings, minAge: autoInterval)
        var parts: [String] = []
        if r.added > 0 { parts.append("Auto sync: \(r.added) new transactions") }
        if !r.needsSignIn.isEmpty { parts.append("Sign in again: \(r.needsSignIn.joined(separator: ", "))") }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// Opens Google sign-in, saves the inbox the user picked (or re-picked, with `loginHint`), and syncs it.
    static func connect(context: ModelContext, settings: AppSettings, webAuth: WebAuthenticationSession,
                        loginHint: String? = nil, onProgress: (String) -> Void) async throws -> (email: String, result: GmailSync.Result) {
        onProgress("Opening Google sign-in…")
        let tokens = try await GmailAuth.signIn(clientId: settings.googleClientId, session: webAuth, loginHint: loginHint)
        let email = try await GmailClient(accessToken: tokens.access).profileEmail()
        if let refresh = tokens.refresh { GmailAuth.saveRefresh(refresh, for: email) }
        let store = Store(context: context)
        let account = store.addAccount(email)
        let r = try await GmailSync(store: store, settings: settings).run(account: account, accessToken: tokens.access, onProgress: onProgress)
        if r.added > 0 { await BudgetNotifier.check(context: context, settings: settings) }
        return (email, r)
    }

    /// Disconnects an inbox. Returns how many transactions were deleted.
    static func remove(context: ModelContext, email: String, deleteTransactions: Bool) async -> Int {
        await GmailAuth.disconnect(email)
        return Store(context: context).removeAccount(email, deleteTransactions: deleteTransactions)
    }

    /// The single-account version kept one refresh token and no address. Find which inbox it was
    /// (Gmail profile), keep it as a connected account and tag its transactions. If Google refuses the
    /// old token, it is dropped and the user simply connects the inbox again.
    private static func migrateLegacyAccount(store: Store, settings: AppSettings) async {
        guard let legacy = Keychain.get(GmailAuth.legacyRefreshKey) else { return }
        guard let token = (try? await GmailAuth.accessTokenFromRefresh(key: GmailAuth.legacyRefreshKey,
                                                                       clientId: settings.googleClientId)) ?? nil else { return }
        guard let email = try? await GmailClient(accessToken: token).profileEmail() else { return } // offline: retry next time
        GmailAuth.saveRefresh(legacy, for: email)
        Keychain.set(nil, for: GmailAuth.legacyRefreshKey)
        store.addAccount(email, lastSync: settings.lastGmailSync)
        store.assignUnownedGmail(to: email)
    }
}
