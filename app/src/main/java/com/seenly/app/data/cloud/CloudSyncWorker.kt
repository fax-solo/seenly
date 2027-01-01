package com.seenly.app.data.cloud

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.seenly.app.SeenlyApp
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome

/** Saves what changed after the app is closed, as soon as there is a connection. */
class CloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val result = (applicationContext as SeenlyApp).container.cloudRepository.sync()
        return if (result.worthRetrying() && runAttemptCount < 5) Result.retry() else Result.success()
    }

    companion object {
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("seenly_cloud", ExistingWorkPolicy.REPLACE, request)
        }
    }
}

/** The connection or the server is the trouble, so the same again may work later. */
internal fun Outcome<*>.worthRetrying(): Boolean =
    this is Outcome.Failure && (error is AppError.Offline || error is AppError.Unavailable)
