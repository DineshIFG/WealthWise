package app.wealthwise.gmail

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.wealthwise.WealthWiseApp
import java.util.concurrent.TimeUnit

/** Background sync of all connected Gmail inboxes about every 6 hours when online. Never shows UI. */
class GmailSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as WealthWiseApp).container
        return try {
            // Every connected inbox; skips inboxes synced in the last hour (e.g. when the app was opened).
            container.gmailSync.syncAllSilently(applicationContext, minAgeMillis = TimeUnit.HOURS.toMillis(1))
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val NAME = "gmail-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<GmailSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
