package com.kevin.personalmusic

import android.content.Context
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class PlaylistSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val notificationId = 71

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val api = ServerApiProvider.create(applicationContext)
        val accountId = api.savedAccountId()
        if (accountId.isBlank()) return@withContext Result.success()
        val store = OfflineStore(applicationContext)
        try {
            if (!store.hasBackgroundSyncWork(accountId)) return@withContext Result.success()
            setForeground(foregroundInfo())
            val snapshot = api.loadLibrary()
            if (snapshot.userId != accountId) return@withContext Result.success()
            store.saveSnapshot(accountId, snapshot)
            val listeningReport = api.syncListeningEvents(store.pendingEvents(accountId))
            store.removeAcceptedEvents(listeningReport.accepted)
            val rejectedListeningEventCount = listeningReport.rejected.size
            val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val progressTracker = OfflineSyncProgressTracker()
            val report = store.syncSelectedPlaylists(api, accountId, snapshot) { title, done, total ->
                val progress = OfflineSyncProgress.fromBytes(done, total)
                if (progressTracker.shouldPublish(title, progress)) {
                    notificationManager.notify(notificationId, notification(progress))
                }
            }
            snapshot.tracks.filter { store.localFile(accountId, it.id, it.contentSha256, it.byteSize) != null }
                .forEach { runCatching { store.cacheArtwork(api, accountId, it) } }
            val backgroundSyncFailed = OfflineSyncStatusPolicy.hasFailures(report.failures.size, rejectedListeningEventCount)
            if (report.failures.isNotEmpty()) {
                store.setBackgroundSyncFailed(accountId, true)
                Result.retry()
            } else {
                if (backgroundSyncFailed) {
                    store.setBackgroundSyncFailed(accountId, true)
                } else if (!report.deferredByWifiOnly) {
                    store.setBackgroundSyncFailed(accountId, false)
                }
                Result.success()
            }
        } catch (_: IOException) {
            store.setBackgroundSyncFailed(accountId, true)
            Result.retry()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            store.setBackgroundSyncFailed(accountId, true)
            Result.retry()
        } finally {
            store.close()
        }
    }

    private fun foregroundInfo(): androidx.work.ForegroundInfo {
        ensureNotificationChannel()
        val progress = OfflineSyncProgress.fromBytes(0, 0)
        val notification = notification(progress)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            androidx.work.ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else androidx.work.ForegroundInfo(notificationId, notification)
    }

    private fun notification(progress: OfflineSyncProgress): Notification {
        val channelId = "offline_sync"
        return Notification.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Syncing offline music")
            .setContentText(progress.message)
            .setProgress(100, progress.percent ?: 0, progress.percent == null)
            .setOngoing(true)
            .build()
    }

    private fun ensureNotificationChannel() {
        val channelId = "offline_sync"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Offline music sync", NotificationManager.IMPORTANCE_LOW))
        }
    }
}

object PlaylistSyncScheduler {
    private const val UNIQUE_WORK_NAME = "personal_music_offline_sync"

    fun refresh(context: Context) {
        val appContext = context.applicationContext
        val api = ServerApiProvider.create(appContext)
        val accountId = api.savedAccountId()
        val store = OfflineStore(appContext)
        val (hasWork, wifiOnly) = try {
            (accountId.isNotBlank() && store.hasBackgroundSyncWork(accountId)) to store.wifiOnly()
        } finally {
            store.close()
        }
        if (!hasWork) {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder().setRequiredNetworkType(networkType).build()
        val work = PeriodicWorkRequestBuilder<PlaylistSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, work
        )
    }
}
