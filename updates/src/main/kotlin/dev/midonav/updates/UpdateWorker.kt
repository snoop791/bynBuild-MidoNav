package dev.midonav.updates

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.midonav.core.connectivity.ConnectivityMonitor
import dev.midonav.core.network.DownloadProgress
import dev.midonav.core.network.OkHttpDownloadClient
import dev.midonav.core.prefs.AppPreferences
import dev.midonav.offline.RegionCatalog
import dev.midonav.offline.RegionManager
import dev.midonav.storage.MidoNavDatabase
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Shared factory so workers and the app build identical clients. */
object UpdateKit {
    fun httpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun regionManager(context: Context): RegionManager = RegionManager(
        context = context,
        downloadClient = OkHttpDownloadClient(httpClient()),
        regionDao = MidoNavDatabase.get(context).regions(),
    )

    const val PREFS_NAME = "midonav_pending_update"
    const val KEY_APK_PATH = "apk_path"
    const val KEY_APK_VERSION = "apk_version"
}

/**
 * Periodic background job (WorkManager): when a connection is available it
 * checks software + map/content/config catalogs, downloads a verified APK in
 * the background (the user confirms via Android's installer), and enqueues
 * newer region packs. Honors the Wi-Fi-only / battery settings and keeps the
 * last working region versions on any failure.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = AppPreferences(context)
        val connectivity = ConnectivityMonitor(context).current()
        if (!connectivity.available) return Result.success()

        val downloadOnMobile = prefs.downloadOnMobile.first()
        if (connectivity.isMetered && !downloadOnMobile) return Result.success()

        return runCatching {
            val http = UpdateKit.httpClient()
            val checker = UpdateChecker(context, http)

            // 1) Software update (direct channel) — download & verify, never auto-install.
            if (prefs.autoUpdateSoftware.first()) {
                checker.checkSoftware()?.let { update ->
                    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                    val apk = File(dir, "midonav-${update.versionName}.apk")
                    val client = OkHttpDownloadClient(http)
                    var ok = false
                    client.download(update.apkUrl, apk, update.sha256).collect { progress ->
                        if (progress is DownloadProgress.Done) ok = true
                    }
                    if (ok) {
                        context.getSharedPreferences(UpdateKit.PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(UpdateKit.KEY_APK_PATH, apk.absolutePath)
                            .putString(UpdateKit.KEY_APK_VERSION, update.versionName)
                            .apply()
                        notifyUpdateReady(context, update.versionName)
                    }
                }
            }

            // 2) Maps/content/config: newer packs for installed regions.
            if (prefs.autoUpdateMaps.first() || prefs.autoUpdateContent.first()) {
                val catalog = checker.fetchRemoteCatalog()?.entries?.takeIf { it.isNotEmpty() }
                    ?: RegionCatalog.entries
                val manager = UpdateKit.regionManager(context)
                val installed = manager.installedMetas().associate { it.regionId to it.version }
                checker.pendingMapUpdates(catalog, installed).forEach { entry ->
                    UpdateScheduler.enqueueMapDownload(context, entry.id)
                }
            }

            prefs.setLastUpdateCheck(System.currentTimeMillis())
            Result.success()
        }.getOrElse {
            // Transient network problems are worth a retry; anything else fails cleanly.
            if (it is java.io.IOException) Result.retry() else Result.failure()
        }
    }

    private fun notifyUpdateReady(context: Context, version: String) {
        runCatching {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel("midonav_updates", "Updates", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pending = PendingIntent.getActivity(
                context, 7, launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, "midonav_updates")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("MidoNav $version is ready")
                .setContentText("Tap to install the verified update")
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            manager.notify(2002, notification)
        }
    }
}

/**
 * Downloads and installs one region pack in the background with progress
 * reporting. Resume + integrity + rollback are handled by [RegionManager].
 */
class MapDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val regionId = inputData.getString(KEY_REGION_ID) ?: return Result.failure()
        val entry = RegionCatalog.byId(regionId) ?: return Result.failure()
        val manager = UpdateKit.regionManager(applicationContext)
        var failure: Throwable? = null
        manager.downloadRegion(entry).collect { progress ->
            when (progress) {
                is DownloadProgress.Running -> setProgressAsync(
                    workDataOf(KEY_PROGRESS to progress.fraction.toDouble()),
                )
                is DownloadProgress.Done -> Unit
                is DownloadProgress.Failed -> failure = progress.error
            }
        }
        return if (failure == null) Result.success()
        else if (failure is java.io.IOException) Result.retry() else Result.failure()
    }

    companion object {
        const val KEY_REGION_ID = "region_id"
        const val KEY_PROGRESS = "progress"

        fun input(regionId: String): Data = workDataOf(KEY_REGION_ID to regionId)
    }
}
