package dev.midonav.updates

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Scheduling entry points for automatic updates. The periodic check runs
 * daily over unmetered connections when possible (the worker itself also
 * respects the user's mobile-data setting), with exponential backoff.
 */
object UpdateScheduler {

    private const val PERIODIC_NAME = "midonav_periodic_updates"

    fun schedulePeriodic(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request,
        )
    }

    /** Immediate one-off check (e.g. from the Updates screen or on app start online). */
    fun checkNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "midonav_check_now", ExistingWorkPolicy.REPLACE, request,
        )
    }

    fun enqueueMapDownload(context: Context, regionId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<MapDownloadWorker>()
            .setInputData(MapDownloadWorker.input(regionId))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .addTag("region-$regionId")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "midonav_region_$regionId", ExistingWorkPolicy.APPEND_OR_REPLACE, request,
        )
    }
}
