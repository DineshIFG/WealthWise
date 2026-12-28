package app.wealthwise.data

import android.content.Context
import app.wealthwise.core.CheckInStreak
import app.wealthwise.core.Currencies
import app.wealthwise.core.IncomeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/** Small key-value settings stored in SharedPreferences. Per-inbox Gmail state lives in the email_accounts table. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("wealthwise", Context.MODE_PRIVATE)

    init {
        // Installs from before the setup screen used AED without saving it: keep that for them.
        if (!prefs.contains(KEY_CURRENCY) && !prefs.contains(KEY_SETUP_DONE)) {
            val existing = context.getDatabasePath("wealthwise.db").exists()
            prefs.edit().apply {
                putBoolean(KEY_SETUP_DONE, existing)
                if (existing) putString(KEY_CURRENCY, "AED")
            }.apply()
        }
    }

    private val _setupDone = MutableStateFlow(prefs.getBoolean(KEY_SETUP_DONE, true))
    /** False on a new install until the user has chosen a currency on the setup screen. */
    val setupDone: StateFlow<Boolean> = _setupDone

    private val _currency = MutableStateFlow(prefs.getString(KEY_CURRENCY, null) ?: suggestCurrency(context))
    /** The app currency: totals, budgets and the cash wallet are shown in it. */
    val currency: StateFlow<String> = _currency

    private val _plannedIncome = MutableStateFlow(prefs.getLong(KEY_PLANNED_INCOME, 0L))
    /** What the user expects to earn each month, in the app currency. 0 when not set. */
    val plannedIncomeMinor: StateFlow<Long> = _plannedIncome

    private val _incomeType = MutableStateFlow(IncomeType.parse(prefs.getString(KEY_INCOME_TYPE, null)))
    val incomeType: StateFlow<IncomeType> = _incomeType

    private val _streak = MutableStateFlow(
        CheckInStreak(
            prefs.getLong(KEY_CHECK_IN_DAY, -1L).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay),
            prefs.getInt(KEY_CHECK_IN_COUNT, 0),
            prefs.getInt(KEY_CHECK_IN_BEST, 0),
        ),
    )
    val streak: StateFlow<CheckInStreak> = _streak

    private val _checkInReminder = MutableStateFlow(prefs.getBoolean(KEY_CHECK_IN_REMINDER, true))
    val checkInReminder: StateFlow<Boolean> = _checkInReminder

    private val _billReminders = MutableStateFlow(prefs.getBoolean(KEY_BILL_REMINDERS, true))
    val billReminders: StateFlow<Boolean> = _billReminders

    private val _weeklyRecap = MutableStateFlow(prefs.getBoolean(KEY_WEEKLY_RECAP, true))
    val weeklyRecap: StateFlow<Boolean> = _weeklyRecap

    private val _treatAtmAsCash = MutableStateFlow(prefs.getBoolean(KEY_ATM_AS_CASH, true))
    /**
     * On (default): an ATM withdrawal moves money from the bank into the cash wallet and is not spending;
     * the cash payments added by hand are the spending. Off: the withdrawal itself counts as spending.
     */
    val treatAtmAsCash: StateFlow<Boolean> = _treatAtmAsCash

    private val _budgetAlerts = MutableStateFlow(prefs.getBoolean(KEY_BUDGET_ALERTS, true))
    /** Notify when a category reaches 80% and 100% of its monthly budget. */
    val budgetAlerts: StateFlow<Boolean> = _budgetAlerts

    /** Keys of budget alerts already shown (see BudgetAlerts.key), current month only. */
    var sentBudgetAlerts: Set<String>
        get() = prefs.getStringSet(KEY_SENT_ALERTS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_SENT_ALERTS, value.toSet()).apply()

    fun finishSetup() {
        prefs.edit().putBoolean(KEY_SETUP_DONE, true).apply()
        _setupDone.value = true
    }

    fun setPlannedIncome(minor: Long) {
        prefs.edit().putLong(KEY_PLANNED_INCOME, minor).apply()
        _plannedIncome.value = minor
    }

    fun setIncomeType(value: IncomeType) {
        prefs.edit().putString(KEY_INCOME_TYPE, value.name).apply()
        _incomeType.value = value
    }

    fun checkIn(today: LocalDate) {
        val s = _streak.value.checkIn(today)
        prefs.edit()
            .putLong(KEY_CHECK_IN_DAY, s.lastDay?.toEpochDay() ?: -1L)
            .putInt(KEY_CHECK_IN_COUNT, s.count)
            .putInt(KEY_CHECK_IN_BEST, s.best)
            .apply()
        _streak.value = s
    }

    fun setCheckInReminder(value: Boolean) {
        prefs.edit().putBoolean(KEY_CHECK_IN_REMINDER, value).apply()
        _checkInReminder.value = value
    }

    fun setBillReminders(value: Boolean) {
        prefs.edit().putBoolean(KEY_BILL_REMINDERS, value).apply()
        _billReminders.value = value
    }

    fun setWeeklyRecap(value: Boolean) {
        prefs.edit().putBoolean(KEY_WEEKLY_RECAP, value).apply()
        _weeklyRecap.value = value
    }

    fun setBudgetAlerts(value: Boolean) {
        prefs.edit().putBoolean(KEY_BUDGET_ALERTS, value).apply()
        _budgetAlerts.value = value
    }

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

    fun setTreatAtmAsCash(value: Boolean) {
        prefs.edit().putBoolean(KEY_ATM_AS_CASH, value).apply()
        _treatAtmAsCash.value = value
    }

    private companion object {
        /** From the mobile network's country, then the SIM's, then the phone's region. Needs no permission. */
        fun suggestCurrency(context: Context): String {
            val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
            return sequenceOf(tm?.networkCountryIso, tm?.simCountryIso, java.util.Locale.getDefault().country)
                .firstNotNullOfOrNull(Currencies::forCountry) ?: "USD"
        }

        const val KEY_SETUP_DONE = "setup_done"
        const val KEY_PLANNED_INCOME = "planned_income"
        const val KEY_INCOME_TYPE = "income_type"
        const val KEY_CHECK_IN_DAY = "check_in_day"
        const val KEY_CHECK_IN_COUNT = "check_in_count"
        const val KEY_CHECK_IN_BEST = "check_in_best"
        const val KEY_CHECK_IN_REMINDER = "check_in_reminder"
        const val KEY_BILL_REMINDERS = "bill_reminders"
        const val KEY_WEEKLY_RECAP = "weekly_recap"
        const val KEY_CURRENCY = "currency"
        const val KEY_LAST_SYNC = "last_gmail_sync"
        const val KEY_ATM_AS_CASH = "treat_atm_as_cash"
        const val KEY_LEGACY_MIGRATED = "legacy_gmail_migrated"
        const val KEY_BUDGET_ALERTS = "budget_alerts"
        const val KEY_SENT_ALERTS = "sent_budget_alerts"
    }
}
