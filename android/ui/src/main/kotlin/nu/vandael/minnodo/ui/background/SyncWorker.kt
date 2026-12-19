package nu.vandael.minnodo.ui.background

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Syncs while the app is in the background (docs/android.md#syncing): every 15 minutes with a
 * network, and once as soon as there is one when changes could not be sent. After the sync the
 * alarms are set anew and the notifications shown.
 */
class SyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val session = Background.session(applicationContext) ?: return Result.success()
        session.sync()
        Background.refresh(applicationContext)
        val status = session.status.value
        // Changes that could not be sent are tried again later; the periodic sync just waits.
        return if (SEND in tags && status.offline && status.unsent > 0) Result.retry() else Result.success()
    }

    internal companion object {
        private const val PERIODIC = "minnodo-sync"
        private const val SEND = "minnodo-send"
        private const val INTERVAL_MINUTES = 15L

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Syncs every 15 minutes from now on, with a network. */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES).setConstraints(network).build(),
            )
        }

        /** Syncs once as soon as there is a network, to send the changes made without one. */
        fun sendSoon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                SEND,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).addTag(SEND).build(),
            )
        }

        /** Stops syncing in the background, as when the user logs out. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).apply {
                cancelUniqueWork(PERIODIC)
                cancelUniqueWork(SEND)
            }
        }
    }
}
