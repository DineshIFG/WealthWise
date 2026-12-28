package app.wealthwise.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.wealthwise.R
import app.wealthwise.core.BudgetAlerts
import app.wealthwise.core.SpendItem
import app.wealthwise.core.Summaries
import app.wealthwise.data.AppDatabase
import app.wealthwise.data.Settings
import app.wealthwise.data.key
import app.wealthwise.data.toYearMonth
import app.wealthwise.ui.MainActivity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.YearMonth

/**
 * Local notifications when a category reaches 80% and 100% of its monthly budget (no server).
 * Checked after each Gmail sync (app open, background worker, Sync all) and after a payment added by hand.
 * Each threshold fires once per category per month; the rules live in core [BudgetAlerts].
 */
class BudgetNotifier(context: Context, private val db: AppDatabase, private val settings: Settings) {
    private val app = context.applicationContext
    private val lock = Mutex()

    /** True when Android lets WealthWise post notifications (Android 13+ permission and the app's system switch). */
    fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(app).areNotificationsEnabled()
    }

    /**
     * Posts the alerts that are due for this month, in the app currency.
     * With [silent], due alerts are only marked as shown (the user just set the limit and sees the bar).
     * When notifications are off nothing is marked, so the alert still comes once they are allowed.
     */
    suspend fun check(silent: Boolean = false) = lock.withLock {
        if (!settings.budgetAlerts.value) return@withLock
        val month = YearMonth.now()
        val limits = db.budgets().list().associate { it.category to it.limitMinor }
        val sent = BudgetAlerts.keepMonth(settings.sentBudgetAlerts, month)
        if (limits.isEmpty()) { settings.sentBudgetAlerts = sent; return@withLock }
        val items = db.transactions().inMonth(month.key()).map {
            SpendItem(it.yearMonth.toYearMonth(), it.category, it.merchant, it.amountMinor, it.currency, it.txKind, it.txWallet)
        }
        val result = BudgetAlerts.check(Summaries.budgets(items, month, limits, settings.currency.value), sent)
        if (result.newKeys.isEmpty()) { settings.sentBudgetAlerts = sent; return@withLock }
        if (!silent) {
            if (!canPost()) return@withLock
            result.alerts.forEach { post(it) }
        }
        settings.sentBudgetAlerts = sent + result.newKeys
    }

    @android.annotation.SuppressLint("MissingPermission") // checked in canPost()
    private fun post(a: BudgetAlerts.Alert) {
        val open = PendingIntent.getActivity(
            app, 0,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_BUDGETS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Lock screen shows only this, without category or amounts.
        val public = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_budget)
            .setContentTitle(BudgetAlerts.PUBLIC_TITLE)
            .setContentText(BudgetAlerts.PUBLIC_BODY)
            .build()
        val n = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_budget)
            .setContentTitle(a.title)
            .setContentText(a.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(a.body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // One notification per category: "exceeded" replaces "at 80%".
        NotificationManagerCompat.from(app).notify(TAG, a.category.hashCode(), n)
    }

    companion object {
        const val CHANNEL_ID = "budget_alerts"
        private const val TAG = "budget"

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val ch = NotificationChannel(CHANNEL_ID, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a category reaches 80% and 100% of its monthly budget"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }
}
