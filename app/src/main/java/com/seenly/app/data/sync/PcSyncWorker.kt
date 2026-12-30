package com.seenly.app.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.seenly.app.SeenlyApp
import java.util.concurrent.TimeUnit

/** Checks the PC now and then on Wi-Fi. Finding it switched off is normal, not a failure. */
class PcSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        (applicationContext as SeenlyApp).container.pcSyncRepository.sync()
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK = "seenly_pc_sync"

        fun schedule(context: Context, paired: Boolean) {
            val workManager = WorkManager.getInstance(context)
            if (!paired) {
                workManager.cancelUniqueWork(UNIQUE_WORK)
                return
            }
            val request = PeriodicWorkRequestBuilder<PcSyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build()
            workManager.enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
