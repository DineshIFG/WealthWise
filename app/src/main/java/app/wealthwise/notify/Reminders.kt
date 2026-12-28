package app.wealthwise.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.wealthwise.R
import app.wealthwise.WealthWiseApp
import app.wealthwise.core.DatedItem
import app.wealthwise.core.IncomeType
import app.wealthwise.core.Money
import app.wealthwise.core.WeeklyRecap
import app.wealthwise.data.AppDatabase
import app.wealthwise.data.Settings
import app.wealthwise.data.toItem
import app.wealthwise.ui.MainActivity
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * The evening notifications: bills due, the weekly recap on Sunday, and the daily check-in.
 * Each has its own switch in Settings. No ads in any of them, and the lock screen shows no amounts.
 */
class Reminders(
    context: Context,
    private val db: AppDatabase,
    private val settings: Settings,
    private val budgetNotifier: BudgetNotifier,
) {
    private val app = context.applicationContext

    suspend fun runEvening(today: LocalDate) {
        if (!budgetNotifier.canPost()) return
        if (settings.billReminders.value) { remindBills(today); remindCredit(today) }
        val recapShown = today.dayOfWeek == DayOfWeek.SUNDAY && settings.weeklyRecap.value && remindRecap(today)
        // At most one "come back" notification an evening, bills aside.
        if (!recapShown && settings.checkInReminder.value && settings.streak.value.remindOn(today)) {
            val days = settings.streak.value.current(today)
            post(
                ID_CHECK_IN, if (settings.incomeType.value == IncomeType.BUSINESS) "Close your day" else "Check today's spending",
                if (days > 1) "It takes a few seconds and keeps your $days-day streak." else "It takes a few seconds: is everything there?",
                MainActivity.OPEN_HOME,
            )
        }
    }

    /** Once per due date, from the evening before. */
    private suspend fun remindBills(today: LocalDate) {
        val due = db.bills().list().filter { it.nextDue <= today.plusDays(1) && it.remindedForEpochDay != it.nextDueEpochDay }
        if (due.isEmpty()) return
        val text = due.joinToString("\n") { b ->
            val day = when {
                b.nextDue > today -> "tomorrow"
                b.nextDue == today -> "today"
                else -> "overdue"
            }
            "${b.name}: ${Money.format(b.amountMinor, b.currency)}, $day"
        }
        post(ID_BILLS, if (due.size == 1) "Bill due" else "${due.size} bills due", text, MainActivity.OPEN_BILLS)
        due.forEach { db.bills().markReminded(it.id, it.nextDueEpochDay) }
    }

    /** Once per reminder day, while there is still something to settle. */
    private suspend fun remindCredit(today: LocalDate) {
        val due = db.credit().listPeople()
            .filter { p -> p.remindEpochDay != null && p.remindEpochDay <= today.toEpochDay() && p.remindedForEpochDay != p.remindEpochDay }
            .map { it to db.credit().balance(it.id) }
            .filter { it.second != 0L }
        if (due.isEmpty()) return
        val text = due.joinToString("\n") { (p, balance) ->
            if (balance > 0) "${p.name} owes you ${Money.format(balance, p.currency)}" else "You owe ${p.name} ${Money.format(-balance, p.currency)}"
        }
        post(ID_CREDIT, "Credit book", text, MainActivity.OPEN_CREDIT)
        due.forEach { (p, _) -> db.credit().markReminded(p.id, p.remindEpochDay!!) }
    }

    private suspend fun remindRecap(today: LocalDate): Boolean {
        val items = db.transactions().allOldestFirst().map {
            DatedItem(it.date, it.toItem())
        }
        WeeklyRecap.build(items, WeeklyRecap.weekFor(today), settings.currency.value) ?: return false
        post(ID_RECAP, "Your week in money is ready", "See where it went and how it compares with last week.", MainActivity.OPEN_RECAP)
        return true
    }

    @android.annotation.SuppressLint("MissingPermission") // checked in runEvening()
    private fun post(id: Int, title: String, body: String, open: String) {
        val intent = PendingIntent.getActivity(
            app, id,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN, open),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val public = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_budget)
            .setContentTitle("WealthWise reminder")
            .build()
        val n = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_budget)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(app).notify(id, n)
    }

    companion object {
        const val CHANNEL_ID = "reminders"
        // Also the PendingIntent request codes, so each keeps its own destination. Budget alerts use 0.
        private const val ID_BILLS = 101
        private const val ID_RECAP = 102
        private const val ID_CHECK_IN = 103
        private const val ID_CREDIT = 104

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val ch = NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Bills due, the daily check-in and the weekly recap"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }
}

/** Runs [Reminders.runEvening] about 8 PM local time every day. Each run schedules the next one. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val now = LocalDateTime.now()
        // Android may run late (phone off or asleep). Never notify at night: the next evening catches up.
        if (now.hour in 9..22) {
            runCatching { (applicationContext as WealthWiseApp).container.reminders.runEvening(now.toLocalDate()) }
        }
        enqueue(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val NAME = "evening-reminders"
        private val AT: LocalTime = LocalTime.of(20, 0)

        fun schedule(context: Context) = enqueue(context, ExistingWorkPolicy.KEEP)

        private fun enqueue(context: Context, policy: ExistingWorkPolicy) {
            val now = LocalDateTime.now()
            val todayAt = now.toLocalDate().atTime(AT)
            val next = if (now < todayAt.minusMinutes(1)) todayAt else todayAt.plusDays(1)
            val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request)
        }
    }
}
