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

    private val _gmailNeedsSignIn = MutableStateFlow(prefs.getBoolean(KEY_NEEDS_SIGN_IN, false))
    /** True when auto/background sync found that Google needs the user to sign in again. */
    val gmailNeedsSignIn: StateFlow<Boolean> = _gmailNeedsSignIn

    val gmailConnected: Boolean get() = _lastGmailSync.value > 0L

    fun setGmailNeedsSignIn(value: Boolean) {
        prefs.edit().putBoolean(KEY_NEEDS_SIGN_IN, value).apply()
        _gmailNeedsSignIn.value = value
    }

    fun setCurrency(code: String) {
        val c = code.trim().uppercase().take(3)
        prefs.edit().putString(KEY_CURRENCY, c).apply()
        _currency.value = c
    }

    /** Parser version used by the last Gmail sync; see EmailParsers.PARSER_VERSION. */
    var parserVersion: Int
        get() = prefs.getInt(KEY_PARSER_VERSION, 1)
        set(value) { prefs.edit().putInt(KEY_PARSER_VERSION, value).apply() }

    fun setLastGmailSync(millis: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC, millis).apply()
        _lastGmailSync.value = millis
    }

    private companion object {
        const val KEY_CURRENCY = "currency"
        const val KEY_LAST_SYNC = "last_gmail_sync"
        const val KEY_NEEDS_SIGN_IN = "gmail_needs_sign_in"
        const val KEY_PARSER_VERSION = "parser_version"
    }
}
