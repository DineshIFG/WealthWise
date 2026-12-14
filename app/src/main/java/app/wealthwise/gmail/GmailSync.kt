package app.wealthwise.gmail

import android.content.Context
import app.wealthwise.core.EmailParsers
import app.wealthwise.core.ParsedTransaction
import app.wealthwise.data.EmailAccountEntity
import app.wealthwise.data.Repository
import app.wealthwise.data.Settings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pulls new transaction emails from every connected Gmail inbox, parses them, and stores the
 * transactions tagged with the inbox they came from.
 */
class GmailSync(
    private val repo: Repository,
    private val settings: Settings,
    private val budgetNotifier: app.wealthwise.notify.BudgetNotifier,
) {

    data class Result(val scanned: Int, val added: Int, val skipped: Int)

    data class AllResult(
        val added: Int,
        val synced: List<String>,
        /** Inboxes where Google needs the user to sign in again. */
        val needsSignIn: List<String>,
        /** Inboxes that failed for another reason (offline, Google error). */
        val failed: List<String>,
    )

    /** Only one sync at a time (button, app-open and background sync can overlap). */
    private val lock = Mutex()

    val isRunning: Boolean get() = lock.isLocked

    /**
     * Sync every connected inbox without any UI (app open, background, "Sync all").
     * Inboxes synced within [minAgeMillis] are skipped. Returns null if another sync is running.
     */
    suspend fun syncAllSilently(context: Context, minAgeMillis: Long, onProgress: (String) -> Unit = {}): AllResult? {
        if (lock.isLocked) return null
        migrateLegacyAccount(context)
        val now = System.currentTimeMillis()
        var added = 0
        val synced = mutableListOf<String>()
        val needs = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (a in repo.accounts()) {
            if (now - a.lastSyncMillis < minAgeMillis) continue
            try {
                when (val auth = GmailAuth.authorizeSilently(context, a.email)) {
                    is GmailAuth.Outcome.NeedsConsent -> { repo.setNeedsSignIn(a.email, true); needs += a.email }
                    is GmailAuth.Outcome.Token -> {
                        added += syncAccount(a.email, auth.accessToken, onProgress).added
                        synced += a.email
                    }
                }
            } catch (e: GmailClient.AuthExpired) {
                repo.setNeedsSignIn(a.email, true)
                needs += a.email
            } catch (e: Exception) {
                failed += a.email
            }
        }
        return AllResult(added, synced, needs, failed)
    }

    /** Syncs one inbox with a token for that account. */
    suspend fun syncAccount(email: String, accessToken: String, onProgress: (String) -> Unit = {}): Result = lock.withLock {
        val client = GmailClient(accessToken)
        val account = repo.account(email) ?: EmailAccountEntity(email, System.currentTimeMillis())
        // First sync (or the first after the parsers learned new emails) looks back 6 months;
        // later syncs overlap by 2 days to catch late emails.
        val rescan = settings.parserVersion(email) < EmailParsers.PARSER_VERSION
        val since = if (account.lastSyncMillis == 0L || rescan) LocalDate.now().minusMonths(6)
        else Instant.ofEpochMilli(account.lastSyncMillis).atZone(ZoneId.systemDefault()).toLocalDate().minusDays(2)
        val query = "${EmailParsers.GMAIL_QUERY} after:${since.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))}"

        onProgress("Searching $email…")
        val ids = client.listIds(query)
        val parsed = mutableListOf<ParsedTransaction>()
        var skipped = 0
        ids.forEachIndexed { i, id ->
            if (repo.isKnownExternal(id)) { skipped++; return@forEachIndexed }
            onProgress("$email: reading email ${i + 1} of ${ids.size}")
            val msg = client.get(id)
            val tx = EmailParsers.parse(msg)
            if (tx == null) skipped++ else parsed += tx.copy(account = email, fingerprint = msg.rfcMessageId)
        }
        val r = repo.importParsed(parsed)
        repo.markSynced(email, System.currentTimeMillis())
        settings.setParserVersion(email, EmailParsers.PARSER_VERSION)
        // New spending may have pushed a category to 80% / 100% of its budget.
        if (r.added > 0) runCatching { budgetNotifier.check() }
        Result(scanned = ids.size, added = r.added, skipped = skipped + r.duplicates)
    }

    /**
     * Connects a new inbox: checks the token really belongs to [email] (Gmail profile), saves it, then syncs it.
     * Returns the address Google reports, which is what gets saved.
     */
    suspend fun connect(email: String, accessToken: String, onProgress: (String) -> Unit): Pair<String, Result> {
        val actual = GmailClient(accessToken).profileEmail()
        repo.addAccount(actual)
        settings.legacyGmailMigrated = true
        return actual to syncAccount(actual, accessToken, onProgress)
    }

    /** Disconnects an inbox; revokes WealthWise's Google access for it when possible. */
    suspend fun disconnect(context: Context, email: String, deleteTransactions: Boolean): Int {
        runCatching {
            val auth = GmailAuth.authorizeSilently(context, email)
            if (auth is GmailAuth.Outcome.Token) GmailClient.revoke(auth.accessToken)
        }
        return repo.removeAccount(email, deleteTransactions)
    }

    /**
     * The single-account version kept no address. On first start of this version, find which inbox
     * that was (silent token -> Gmail profile), add it as an account with its last sync time, and
     * tag the already synced transactions with it. If Google wants a sign-in, the user simply adds the
     * inbox again; old rows then show as "Gmail".
     */
    private suspend fun migrateLegacyAccount(context: Context) {
        if (settings.legacyGmailMigrated) return
        val last = settings.legacyLastGmailSync
        if (last == 0L || repo.accounts().isNotEmpty()) { settings.legacyGmailMigrated = true; return }
        val auth = runCatching { GmailAuth.authorizeSilently(context, null) }.getOrNull() ?: return // offline: try next time
        if (auth is GmailAuth.Outcome.Token) {
            val email = runCatching { GmailClient(auth.accessToken).profileEmail() }.getOrNull() ?: return
            repo.addAccount(email, lastSyncMillis = last)
            repo.assignUnownedGmail(email)
        }
        settings.legacyGmailMigrated = true
    }
}
