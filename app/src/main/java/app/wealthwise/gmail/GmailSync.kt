package app.wealthwise.gmail

import android.content.Context
import app.wealthwise.core.EmailParsers
import app.wealthwise.core.ParsedTransaction
import app.wealthwise.data.Repository
import app.wealthwise.data.Settings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pulls new transaction emails from Gmail, parses them, and stores the transactions. */
class GmailSync(private val repo: Repository, private val settings: Settings) {

    data class Result(val scanned: Int, val added: Int, val skipped: Int)

    sealed interface SilentOutcome {
        data class Synced(val result: Result) : SilentOutcome
        /** Gmail was never connected, or the last sync is recent enough. */
        data object Skipped : SilentOutcome
        /** Google needs the user to sign in again; tap Connect Gmail. */
        data object NeedsSignIn : SilentOutcome
    }

    /** Only one sync at a time (button, app-open and background sync can overlap). */
    private val lock = Mutex()

    /**
     * Sync without any UI, for app-open and background sync.
     * Runs only if Gmail is connected and the last sync is older than [minAgeMillis].
     */
    suspend fun runSilently(context: Context, minAgeMillis: Long): SilentOutcome {
        if (!settings.gmailConnected) return SilentOutcome.Skipped
        if (System.currentTimeMillis() - settings.lastGmailSync.value < minAgeMillis) return SilentOutcome.Skipped
        if (lock.isLocked) return SilentOutcome.Skipped
        return when (val auth = GmailAuth.authorizeSilently(context)) {
            is GmailAuth.Outcome.NeedsConsent -> {
                settings.setGmailNeedsSignIn(true)
                SilentOutcome.NeedsSignIn
            }
            is GmailAuth.Outcome.Token -> try {
                SilentOutcome.Synced(run(auth.accessToken))
            } catch (e: GmailClient.AuthExpired) {
                settings.setGmailNeedsSignIn(true)
                SilentOutcome.NeedsSignIn
            }
        }
    }

    suspend fun run(accessToken: String, onProgress: (String) -> Unit = {}): Result = lock.withLock {
        val client = GmailClient(accessToken)
        val last = settings.lastGmailSync.value
        // First sync (or the first after the parsers learned new emails) looks back 6 months;
        // later syncs overlap by 2 days to catch late emails.
        val rescan = settings.parserVersion < EmailParsers.PARSER_VERSION
        val since = if (last == 0L || rescan) LocalDate.now().minusMonths(6)
        else java.time.Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).toLocalDate().minusDays(2)
        val query = "${EmailParsers.GMAIL_QUERY} after:${since.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))}"

        onProgress("Searching Gmail…")
        val ids = client.listIds(query)
        val parsed = mutableListOf<ParsedTransaction>()
        var skipped = 0
        ids.forEachIndexed { i, id ->
            if (repo.isKnownExternal(id)) { skipped++; return@forEachIndexed }
            onProgress("Reading email ${i + 1} of ${ids.size}")
            val tx = EmailParsers.parse(client.get(id))
            if (tx == null) skipped++ else parsed += tx
        }
        val r = repo.importParsed(parsed)
        settings.setLastGmailSync(System.currentTimeMillis())
        settings.parserVersion = EmailParsers.PARSER_VERSION
        settings.setGmailNeedsSignIn(false)
        Result(scanned = ids.size, added = r.added, skipped = skipped + r.duplicates)
    }
}
