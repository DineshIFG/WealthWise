package app.wealthwise.gmail

import android.util.Base64
import app.wealthwise.core.EmailMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId

/** Minimal Gmail REST client (read-only). */
class GmailClient(private val accessToken: String) {

    class AuthExpired : Exception("Gmail sign-in expired")

    /** Lists message ids matching a Gmail search query, newest first. */
    suspend fun listIds(query: String, max: Int = 500): List<String> = withContext(Dispatchers.IO) {
        val ids = mutableListOf<String>()
        var page: String? = null
        do {
            val url = buildString {
                append("$BASE/messages?maxResults=100&q=").append(enc(query))
                page?.let { append("&pageToken=").append(enc(it)) }
            }
            val json = httpGet(url)
            json.optJSONArray("messages")?.let { arr ->
                for (i in 0 until arr.length()) ids += arr.getJSONObject(i).getString("id")
            }
            page = json.optString("nextPageToken").takeIf { it.isNotEmpty() }
        } while (page != null && ids.size < max)
        ids.take(max)
    }

    /** The address of the inbox this token reads, e.g. "me@gmail.com". */
    suspend fun profileEmail(): String = withContext(Dispatchers.IO) {
        httpGet("$BASE/profile").getString("emailAddress").lowercase()
    }

    suspend fun get(id: String): EmailMessage = withContext(Dispatchers.IO) {
        val json = httpGet("$BASE/messages/${enc(id)}?format=full")
        val payload = json.getJSONObject("payload")
        val headers = payload.optJSONArray("headers")
        fun header(name: String): String {
            if (headers == null) return ""
            for (i in 0 until headers.length()) {
                val h = headers.getJSONObject(i)
                if (h.getString("name").equals(name, ignoreCase = true)) return h.getString("value")
            }
            return ""
        }
        val date = Instant.ofEpochMilli(json.getString("internalDate").toLong()).atZone(ZoneId.systemDefault()).toLocalDate()
        EmailMessage(
            id = id,
            from = header("From"),
            subject = header("Subject"),
            body = extractBody(payload),
            date = date,
            rfcMessageId = header("Message-ID").ifEmpty { header("Message-Id") }.trim().lowercase().ifEmpty { null },
        )
    }

    private fun extractBody(payload: JSONObject): String {
        findPart(payload, "text/plain")?.let { return it }
        findPart(payload, "text/html")?.let { return htmlToText(it) }
        return ""
    }

    private fun findPart(part: JSONObject, mime: String): String? {
        if (part.optString("mimeType") == mime) {
            val data = part.optJSONObject("body")?.optString("data").orEmpty()
            if (data.isNotEmpty()) return String(Base64.decode(data, Base64.URL_SAFE), Charsets.UTF_8)
        }
        val parts = part.optJSONArray("parts") ?: return null
        for (i in 0 until parts.length()) findPart(parts.getJSONObject(i), mime)?.let { return it }
        return null
    }

    private fun htmlToText(html: String): String = html
        .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
        .replace(Regex("(?i)<br\\s*/?>|</(p|div|tr|li|h[1-6])>"), "\n")
        .replace(Regex("(?i)</t[dh]>"), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&quot;", "\"")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n\\s*\\n+"), "\n")

    private fun httpGet(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            val code = conn.responseCode
            if (code == 401) throw AuthExpired()
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                error("Gmail API error $code: ${err.take(300)}")
            }
            return JSONObject(conn.inputStream.bufferedReader().readText())
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val BASE = "https://gmail.googleapis.com/gmail/v1/users/me"

        /** Removes WealthWise's access to this Google account (best effort; the user can also do it at myaccount.google.com). */
        suspend fun revoke(accessToken: String): Boolean = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL("https://oauth2.googleapis.com/revoke").openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 15_000
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    conn.outputStream.use { it.write("token=${URLEncoder.encode(accessToken, "UTF-8")}".toByteArray()) }
                    conn.responseCode in 200..299
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
        }
    }
}
