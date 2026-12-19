package com.elderadio.app.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.elderadio.app.EldeRadioApplication
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class DailySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return createForegroundInfo(
            status = "Checking for new audiobooks...",
            percent = -1
        )
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as EldeRadioApplication
        val settings = app.settingsRepository.getSettings()

        // Promote to a dataSync Foreground Service so downloads continue reliably when the screen locks!
        runCatching {
            setForeground(createForegroundInfo("Checking for new audiobooks...", -1))
        }

        // Hold a partial wake lock while actively syncing so the CPU doesn't sleep mid-download
        val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "EldeRadio:BookSyncWakeLock"
        )?.apply {
            setReferenceCounted(false)
            acquire(30L * 60L * 1000L) // 30-minute safety timeout
        }

        val notificationManager =
            applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        return try {
            coroutineScope {
                var lastNotifiedMs = 0L
                val progressJob: Job = launch {
                    app.syncEngine.progress.collect { prog ->
                        if (!prog.isSyncing) return@collect
                        val now = System.currentTimeMillis()
                        if (now - lastNotifiedMs >= 900L) {
                            lastNotifiedMs = now
                            val text = buildNotificationText(prog)
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                buildNotification(text, prog.currentFilePercent)
                            )
                        }
                    }
                }

                try {
                    val activeBookId = app.playerController.activePlayingBookId()
                    if (settings.isDriveConfigured) {
                        app.syncEngine.syncNow(activePlayingBookId = activeBookId)
                    }

                    // Sync configured RSS podcast feeds (e.g., BBC Shipping Forecast)
                    try {
                        app.podcastSyncEngine.syncAllFeeds(
                            activePlayingBookId = activeBookId,
                            onProgress = { p -> app.syncEngine.updateExternalProgress(p) }
                        )
                    } finally {
                        app.syncEngine.updateExternalProgress(SyncProgress(isSyncing = false))
                    }

                    if (settings.controlCentreUrl.isNotBlank() || settings.githubRepo.isNotBlank()) {
                        app.gitHubUpdater.checkAndDownloadUpdate()
                    }
                } finally {
                    progressJob.cancel()
                }
            }
            Result.success()
        } finally {
            if (wakeLock?.isHeld == true) {
                runCatching { wakeLock.release() }
            }
        }
    }

    private fun buildNotificationText(prog: SyncProgress): String {
        val base = prog.statusMessage.ifBlank { "Syncing audiobooks..." }
        return if (prog.filesTotal > 0) {
            "$base (${prog.filesCompleted + 1} of ${prog.filesTotal})"
        } else {
            base
        }
    }

    private fun createForegroundInfo(status: String, percent: Int): ForegroundInfo {
        val notification = buildNotification(status, percent)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(statusText: String, percent: Int): Notification {
        ensureNotificationChannel()
        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("EldeRadio Sync")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (percent in 0..100) {
            builder.setProgress(100, percent, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun ensureNotificationChannel() {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Audiobook Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress while downloading audiobooks in the background"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "elderadio_daily_sync"
        private const val IMMEDIATE_WORK_NAME = "elderadio_manual_sync"
        private const val CHANNEL_ID = "elderadio_sync"
        private const val NOTIFICATION_ID = 4201

        fun scheduleDailySync(context: Context, wifiOnly: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<DailySyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun enqueueImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<DailySyncWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
