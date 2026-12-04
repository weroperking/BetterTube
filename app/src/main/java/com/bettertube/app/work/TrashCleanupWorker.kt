package com.bettertube.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bettertube.app.util.MediaLibraryActions
import java.util.concurrent.TimeUnit

class TrashCleanupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
                MediaLibraryActions.purgeExpiredTrash(applicationContext)
                Result.success()
            }
            .getOrElse { Result.retry() }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "bettertube_trash_30_day_cleanup"

        fun schedulePeriodic(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<TrashCleanupWorker>(1, TimeUnit.DAYS)
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
        }
    }
}
