package com.seenly.app.data.trakt

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.seenly.app.SeenlyApp
import java.util.concurrent.TimeUnit
import androidx.work.BackoffPolicy

/** Runs or resumes a Trakt import in the background once the network is available. */
class TraktImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val done = (applicationContext as SeenlyApp).container.traktImportRepository.carryOn()
        return if (done) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "seenly_trakt_import"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<TraktImportWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
