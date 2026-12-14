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
        app.wealthwise.gmail.GmailSyncWorker.schedule(this)
    }
}

/** Simple manual dependency container. */
class AppContainer(context: Application) {
    val settings = Settings(context)
    val db = AppDatabase.get(context)
    val repo = Repository(db, settings)
    val gmailSync = GmailSync(repo, settings)
    val ads = Ads(context)
}
