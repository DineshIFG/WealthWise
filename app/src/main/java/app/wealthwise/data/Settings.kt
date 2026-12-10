package app.wealthwise.data

import android.content.Context
import app.wealthwise.core.Currencies
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small key-value settings stored in SharedPreferences. Per-inbox Gmail state lives in the email_accounts table. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("wealthwise", Context.MODE_PRIVATE)

    private val _currency = MutableStateFlow(prefs.getString(KEY_CURRENCY, "AED") ?: "AED")
    /** The app currency: totals, budgets and the cash wallet are shown in it. */
    val currency: StateFlow<String> = _currency

    private val _treatAtmAsCash = MutableStateFlow(prefs.getBoolean(KEY_ATM_AS_CASH, true))
    /**
     * On (default): an ATM withdrawal moves money from the bank into the cash wallet and is not spending;
     * the cash payments added by hand are the spending. Off: the withdrawal itself counts as spending.
     */
    val treatAtmAsCash: StateFlow<Boolean> = _treatAtmAsCash

    /**
     * Last sync from the single-account version (before multiple inboxes). Only read to move that
     * inbox into the email_accounts table on first start of the new version.
     */
    val legacyLastGmailSync: Long get() = prefs.getLong(KEY_LAST_SYNC, 0L)

    /** True once the single-account Gmail setup has been moved to the email_accounts table (or there was none). */
    var legacyGmailMigrated: Boolean
        get() = prefs.getBoolean(KEY_LEGACY_MIGRATED, false)
        set(value) = prefs.edit().putBoolean(KEY_LEGACY_MIGRATED, value).apply()

    fun setCurrency(code: String) {
        val c = Currencies.normalize(code) ?: return
        prefs.edit().putString(KEY_CURRENCY, c).apply()
        _currency.value = c
    }

    /** Parser version used by the last sync of an inbox; see EmailParsers.PARSER_VERSION. */
    fun parserVersion(email: String): Int = prefs.getInt("$KEY_PARSER_VERSION:$email", 1)

    fun setParserVersion(email: String, version: Int) = prefs.edit().putInt("$KEY_PARSER_VERSION:$email", version).apply()

    fun setTreatAtmAsCash(value: Boolean) {
        prefs.edit().putBoolean(KEY_ATM_AS_CASH, value).apply()
        _treatAtmAsCash.value = value
    }

    private companion object {
        const val KEY_CURRENCY = "currency"
        const val KEY_LAST_SYNC = "last_gmail_sync"
        const val KEY_PARSER_VERSION = "parser_version"
        const val KEY_ATM_AS_CASH = "treat_atm_as_cash"
        const val KEY_LEGACY_MIGRATED = "legacy_gmail_migrated"
    }
}
