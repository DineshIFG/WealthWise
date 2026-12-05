package app.wealthwise.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small key-value settings stored in SharedPreferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("wealthwise", Context.MODE_PRIVATE)

    private val _currency = MutableStateFlow(prefs.getString(KEY_CURRENCY, "AED") ?: "AED")
    val currency: StateFlow<String> = _currency

    private val _lastGmailSync = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L))
    /** Epoch millis of the last successful Gmail sync, 0 if never. */
    val lastGmailSync: StateFlow<Long> = _lastGmailSync

    fun setCurrency(code: String) {
        val c = code.trim().uppercase().take(3)
        prefs.edit().putString(KEY_CURRENCY, c).apply()
        _currency.value = c
    }

    fun setLastGmailSync(millis: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC, millis).apply()
        _lastGmailSync.value = millis
    }

    private companion object {
        const val KEY_CURRENCY = "currency"
        const val KEY_LAST_SYNC = "last_gmail_sync"
    }
}
