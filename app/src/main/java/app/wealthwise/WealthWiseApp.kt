package app.wealthwise

import android.app.Application
import app.wealthwise.ads.Ads
import app.wealthwise.data.AppDatabase
import app.wealthwise.data.Repository
import app.wealthwise.data.Settings
import app.wealthwise.gmail.GmailSync

class WealthWiseApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        app.wealthwise.notify.BudgetNotifier.createChannel(this)
        app.wealthwise.gmail.GmailSyncWorker.schedule(this)
        app.wealthwise.notify.Reminders.createChannel(this)
        app.wealthwise.notify.ReminderWorker.schedule(this)
    }
}

/** Simple manual dependency container. */
class AppContainer(context: Application) {
    val settings = Settings(context)
    val db = AppDatabase.get(context)
    val repo = Repository(db, settings)
    val budgetNotifier = app.wealthwise.notify.BudgetNotifier(context, db, settings)
    val reminders = app.wealthwise.notify.Reminders(context, db, settings, budgetNotifier)
    val gmailSync = GmailSync(repo, settings, budgetNotifier)
    val ads = Ads(context)
}
