package com.kevin.personalmusic

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

@RunWith(AndroidJUnit4::class)
class ForegroundSyncNotificationIntegrationTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private var store: OfflineStore? = null
    private var server: MockWebServer? = null
    private var originalSocketFactory: javax.net.ssl.SSLSocketFactory? = null
    private var oneTimeWorkId: java.util.UUID? = null

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        grantNotificationPermission()
        workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(WORK_NAME).result.get(10, TimeUnit.SECONDS)
    }

    @After
    fun tearDown() {
        oneTimeWorkId?.let { workManager.cancelWorkById(it).result.get(10, TimeUnit.SECONDS) }
        workManager.cancelUniqueWork(WORK_NAME).result.get(10, TimeUnit.SECONDS)
        runCatching { store?.close() }
        runCatching { server?.shutdown() }
        ServerApiProvider.useTestClientConfigurer(null)
        originalSocketFactory?.let(HttpsURLConnection::setDefaultSSLSocketFactory)
        originalSocketFactory = null
        clearQaAppState(context)
    }

    @Test
    fun retryConstraintsReplacementAndCancellationAreObservableWithoutWaitingSixHours() {
        verifyWorkerRetriesThroughWorkManager()

        val accountId = "scheduler-instrumentation-account"
        context.getSharedPreferences("device_state", Context.MODE_PRIVATE)
            .edit().putString("account_id", accountId).commit()
        val syncStore = OfflineStore(context).also { store = it }
        val playlist = MusicPlaylist("scheduler-playlist", "Synthetic schedule", emptyList(), "manual")
        syncStore.setPlaylistSync(accountId, playlist, true)
        syncStore.setWifiOnly(true)

        PlaylistSyncScheduler.refresh(context)
        PlaylistSyncScheduler.refresh(context)
        var active = awaitActiveWork()
        assertEquals("Repeated refresh must retain one unique periodic sync", 1, active.size)
        assertEquals("Wi-Fi-only refresh must require an unmetered network", NetworkType.UNMETERED, active.single().constraints.requiredNetworkType)

        syncStore.setWifiOnly(false)
        PlaylistSyncScheduler.refresh(context)
        active = awaitActiveWork()
        assertEquals("Changing sync constraints must still leave one unique work chain", 1, active.size)
        assertEquals("Normal refresh must require connectivity without requiring Wi-Fi", NetworkType.CONNECTED, active.single().constraints.requiredNetworkType)

        syncStore.setPlaylistSync(accountId, playlist, false)
        PlaylistSyncScheduler.refresh(context)
        awaitNoActiveWork()
        assertTrue("Deselecting the final playlist must cancel periodic sync", activeWork().none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })

        context.getSharedPreferences("device_state", Context.MODE_PRIVATE).edit().remove("account_id").commit()
        PlaylistSyncScheduler.refresh(context)
        awaitNoActiveWork()
    }

    @Test
    fun runningSyncShowsItsForegroundNotificationInAndroidNotificationShade() {
        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trustedCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val mock = MockWebServer().apply {
            useHttps(serverCertificates.sslSocketFactory(), false)
            enqueue(MockResponse().setResponseCode(200).setHeadersDelay(20, TimeUnit.SECONDS).setBody("{}"))
            start()
        }
        server = mock
        ServerApiProvider.useTestClientConfigurer { builder ->
            builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
        }
        ServerApi(context).setServerUrl(mock.url("/").toString().trimEnd('/'))
        val accountId = "notification-instrumentation-account"
        context.getSharedPreferences("device_state", Context.MODE_PRIVATE)
            .edit().putString("account_id", accountId).commit()
        val syncStore = OfflineStore(context).also { store = it }
        syncStore.setPlaylistSync(accountId, MusicPlaylist("notification-playlist", "Synthetic notification", emptyList(), "manual"), true)

        val request = OneTimeWorkRequestBuilder<PlaylistSyncWorker>().build()
        oneTimeWorkId = request.id
        workManager.enqueue(request).result.get(10, TimeUnit.SECONDS)
        val running = awaitWork(request.id) { it.state == WorkInfo.State.RUNNING }
        assertEquals(WorkInfo.State.RUNNING, running.state)
        assertEquals("/api/library", mock.takeRequest(5, TimeUnit.SECONDS)?.path)

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val notificationDeadline = SystemClock.elapsedRealtime() + 10_000L
        var activeTitles = emptyList<String>()
        while (SystemClock.elapsedRealtime() < notificationDeadline) {
            activeTitles = notificationManager.activeNotifications.mapNotNull {
                it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            }
            if ("Syncing offline music" in activeTitles) break
            SystemClock.sleep(50L)
        }
        assertTrue("The running worker should register its foreground notification; active titles=$activeTitles", "Syncing offline music" in activeTitles)

        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.pressBack()
        device.openNotification()
        val visible = device.wait(Until.hasObject(By.text("Syncing offline music")), 20_000L)
        val visibleTexts = device.findObjects(By.clazz(android.widget.TextView::class.java)).mapNotNull { it.text?.toString() }
        assertTrue(
            "The running background sync notification should be visible in Android SystemUI; active titles=$activeTitles; visible text=$visibleTexts",
            visible,
        )
        device.pressBack()
    }

    private fun verifyWorkerRetriesThroughWorkManager() {
        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trustedCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val mock = MockWebServer().apply {
            useHttps(serverCertificates.sslSocketFactory(), false)
            enqueue(MockResponse().setResponseCode(503).setBody("synthetic temporary failure"))
            start()
        }
        server = mock
        ServerApiProvider.useTestClientConfigurer { builder ->
            builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
        }
        ServerApi(context).setServerUrl(mock.url("/").toString().trimEnd('/'))
        val accountId = "worker-retry-instrumentation-account"
        context.getSharedPreferences("device_state", Context.MODE_PRIVATE)
            .edit().putString("account_id", accountId).commit()
        val syncStore = OfflineStore(context).also { store = it }
        syncStore.setPlaylistSync(accountId, MusicPlaylist("retry-playlist", "Retry fixture", emptyList(), "manual"), true)

        val request = OneTimeWorkRequestBuilder<PlaylistSyncWorker>().build()
        oneTimeWorkId = request.id
        workManager.enqueue(request).result.get(10, TimeUnit.SECONDS)
        val retried = awaitWork(request.id) { info ->
            info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount > 0
        }
        assertEquals("The worker must perform the isolated failing library request", "/api/library", mock.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals("A transient authenticated-server error must be scheduled for retry", WorkInfo.State.ENQUEUED, retried.state)
        assertTrue("WorkManager must record the failed attempt before retrying", retried.runAttemptCount > 0)
        workManager.cancelWorkById(request.id).result.get(10, TimeUnit.SECONDS)
        awaitWork(request.id) { it.state == WorkInfo.State.CANCELLED }
    }

    private fun activeWork(): List<WorkInfo> = workManager
        .getWorkInfosForUniqueWork(WORK_NAME)
        .get(5, TimeUnit.SECONDS)
        .filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }

    private fun awaitActiveWork(): List<WorkInfo> {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            activeWork().takeIf { it.isNotEmpty() }?.let { return it }
            SystemClock.sleep(50L)
        }
        return activeWork()
    }

    private fun awaitNoActiveWork() {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline && activeWork().isNotEmpty()) SystemClock.sleep(50L)
        assertTrue("No queued/running periodic work should remain", activeWork().isEmpty())
    }

    private fun awaitWork(id: java.util.UUID, predicate: (WorkInfo) -> Boolean): WorkInfo {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        var latest: WorkInfo? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            latest = workManager.getWorkInfoById(id).get(5, TimeUnit.SECONDS)
            if (latest != null && predicate(latest)) return latest
            SystemClock.sleep(50L)
        }
        throw AssertionError("Work $id did not reach the requested state. Last state=$latest")
    }

    private fun grantNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                context.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }

    private companion object {
        const val WORK_NAME = "personal_music_offline_sync"
    }
}
