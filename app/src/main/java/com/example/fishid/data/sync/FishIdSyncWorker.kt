package com.example.fishid.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.fishid.FishIdApplication
import java.util.concurrent.TimeUnit

/**
 * Worker latar belakang berkala dan pemulihan antrean offline menggunakan WorkManager
 * dengan batasan jaringan aktif, kontrol baterai, dan deduplikasi pekerjaan unik.
 */
class FishIdSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? FishIdApplication)?.container ?: return Result.success()
        if (!container.tokenManager.isLoggedIn()) {
            return Result.success()
        }
        val ok = container.syncManager.syncFromBackgroundWorker()
        return when {
            ok -> Result.success()
            runAttemptCount < MAX_RETRY_ATTEMPTS -> Result.retry()
            else -> Result.success()
        }
    }

    companion object {
        private const val MAX_RETRY_ATTEMPTS = 4
    }
}

class FishIdSyncScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun schedulePeriodicSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<FishIdSyncWorker>(
            15, TimeUnit.MINUTES
        )
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun scheduleImmediateOfflineCatchup() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<FishIdSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                15,
                TimeUnit.SECONDS
            )
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_CATCHUP_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelAllSyncWork() {
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(UNIQUE_CATCHUP_WORK_NAME)
    }

    companion object {
        internal const val UNIQUE_PERIODIC_WORK_NAME = "fishyid_periodic_sync"
        internal const val UNIQUE_CATCHUP_WORK_NAME = "fishyid_pending_catchup_sync"
    }
}
