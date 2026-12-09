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
import java.util.concurrent.TimeUnit

class PlaylistSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val api = ServerApi(applicationContext)
        val accountId = api.savedAccountId()
        if (accountId.isBlank()) return@withContext Result.success()
        val store = OfflineStore(applicationContext)
        if (!store.hasBackgroundSyncWork(accountId)) return@withContext Result.success()
        try {
            setForeground(foregroundInfo())
            val snapshot = api.loadLibrary()
            if (snapshot.userId != accountId) return@withContext Result.success()
            store.saveSnapshot(accountId, snapshot)
            val listeningReport = api.syncListeningEvents(store.pendingEvents(accountId))
            store.removeAcceptedEvents(listeningReport.accepted)
            val report = store.syncSelectedPlaylists(api, accountId, snapshot)
            snapshot.tracks.filter { store.localFile(accountId, it.id, it.contentSha256, it.byteSize) != null }
                .forEach { runCatching { store.cacheArtwork(api, accountId, it) } }
            if (report.failures.isNotEmpty()) Result.retry() else Result.success()
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun foregroundInfo(): androidx.work.ForegroundInfo {
        val channelId = "offline_sync"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Offline music sync", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = Notification.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Syncing offline music")
            .setContentText("Updating selected playlists and listening history")
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            androidx.work.ForegroundInfo(71, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else androidx.work.ForegroundInfo(71, notification)
    }
}

object PlaylistSyncScheduler {
    private const val UNIQUE_WORK_NAME = "personal_music_offline_sync"

    fun refresh(context: Context) {
        val appContext = context.applicationContext
        val api = ServerApi(appContext)
        val accountId = api.savedAccountId()
        val store = OfflineStore(appContext)
        if (accountId.isBlank() || !store.hasBackgroundSyncWork(accountId)) {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val networkType = if (store.wifiOnly()) NetworkType.UNMETERED else NetworkType.CONNECTED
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
