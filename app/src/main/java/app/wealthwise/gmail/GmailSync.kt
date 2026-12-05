package app.wealthwise.gmail

import app.wealthwise.core.EmailParsers
import app.wealthwise.core.ParsedTransaction
import app.wealthwise.data.Repository
import app.wealthwise.data.Settings
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pulls new transaction emails from Gmail, parses them, and stores the transactions. */
class GmailSync(private val repo: Repository, private val settings: Settings) {

    data class Result(val scanned: Int, val added: Int, val skipped: Int)

    suspend fun run(accessToken: String, onProgress: (String) -> Unit = {}): Result {
        val client = GmailClient(accessToken)
        val last = settings.lastGmailSync.value
        // First sync looks back 6 months; later syncs overlap by 2 days to catch late emails.
        val since = if (last == 0L) LocalDate.now().minusMonths(6)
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
        return Result(scanned = ids.size, added = r.added, skipped = skipped + r.duplicates)
    }
}
