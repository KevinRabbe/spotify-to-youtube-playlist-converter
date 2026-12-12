package com.kevin.personalmusic

import android.util.Base64
import android.content.ComponentName
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.onElement
import androidx.test.uiautomator.textAsString
import androidx.test.uiautomator.uiAutomator
import androidx.test.uiautomator.watcher.PermissionDialog
import okhttp3.tls.HandshakeCertificates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import java.security.SecureRandom
import android.content.Intent
import android.widget.EditText
import android.widget.TextView

/** End-to-end Android -> emulator host bridge -> isolated FastAPI server coverage. */
@RunWith(AndroidJUnit4::class)
class FastApiBackendIntegrationTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }
    private var api: ServerApi? = null
    private var accountId = ""
    private var offlineStore: OfflineStore? = null
    private var previousSocketFactory: javax.net.ssl.SSLSocketFactory? = null

    @Before
    fun setUp() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Run with verify_fastapi_android_integration.ps1", args.getString("integrationBaseUrl").orEmpty().isNotBlank())
        stopQaPlaybackAndActivity()
        clearQaAppState(context)
    }

    @After
    fun tearDown() {
        runCatching { api?.logout() }
        offlineStore?.close()
        ServerApiProvider.useTestClientConfigurer(null)
        previousSocketFactory?.let(HttpsURLConnection::setDefaultSSLSocketFactory)
        previousSocketFactory = null
        stopQaPlaybackAndActivity()
        clearQaAppState(context)
    }

    private fun stopQaPlaybackAndActivity() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().forEach { it.finish() }
        }
        context.stopService(Intent(context, PlaybackService::class.java))
        SystemClock.sleep(300L)
    }

    @Test
    fun nativeSignInScreenAuthenticatesAndBrowsesIsolatedFastApi() = uiAutomator {
        val args = InstrumentationRegistry.getArguments()
        val certificateDer = Base64.decode(args.getString("integrationCertificateBase64"), Base64.DEFAULT)
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certificateDer)) as java.security.cert.X509Certificate
        val trustedCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate).build()
        previousSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        HttpsURLConnection.setDefaultSSLSocketFactory(trustedCertificates.sslSocketFactory())
        ServerApiProvider.useTestClientConfigurer { builder ->
            builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
        }

        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val fields = checkNotNull(device.wait(Until.findObjects(By.clazz(EditText::class.java)), 10_000L)) {
            "The sign-in screen did not finish rendering its text fields. Visible text: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
        }
        assertEquals("Sign-in form should expose server, username and password fields", 3, fields.size)
        fields[0].text = args.getString("integrationBaseUrl").orEmpty()
        fields[1].text = args.getString("integrationUsername").orEmpty()
        fields[2].text = args.getString("integrationPassword").orEmpty()
        onElement { textAsString() == "Connect and sign in" }.click()
        onElement { textAsString().orEmpty().contains("Signed in · 1 track") }
        onElement { contentDescription == "Library" }.click()
        onElement { textAsString() == "AVD FastAPI fixture" }
        checkNotNull(device.wait(Until.findObject(By.text("Download")), 5_000L)) {
            "The isolated fixture did not expose its individual Download action"
        }.click()
        val savedMessage = "Saved AVD FastAPI fixture for offline playback."
        checkNotNull(device.wait(Until.findObject(By.text(savedMessage)), 15_000L)) {
            "The individual Download action did not finish. Visible text: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
        }
        onElement { contentDescription == "Downloads" }.click()
        onElement { textAsString() == "Downloaded tracks" }
        onElement { textAsString() == "AVD FastAPI fixture" }
        onElement { contentDescription == "Library" }.click()
        onElement { contentDescription?.toString()?.startsWith("Play AVD FastAPI fixture by ") == true }.click()
        onElement { contentDescription == "Playlists" }.click()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            @Suppress("UNCHECKED_CAST")
            val libraryTracks = MainActivity::class.java.getDeclaredField("tracks").apply { isAccessible = true }.get(activity) as List<Track>
            @Suppress("UNCHECKED_CAST")
            val existing = MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }.get(activity) as List<MusicPlaylist>
            val fixture = checkNotNull(libraryTracks.singleOrNull()) { "Expected one isolated library track for the playlist preview." }
            val playlist = MusicPlaylist("qa-preview-playlist", "QA preview collection", listOf(fixture.id), "manual")
            MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }.set(activity, existing + playlist)
            MainActivity::class.java.getDeclaredMethod("openPlaylistEditor", MusicPlaylist::class.java).apply { isAccessible = true }
                .invoke(activity, playlist)
        }
        checkNotNull(device.wait(Until.findObject(By.desc("Preview AVD FastAPI fixture")), 10_000L)) {
            "The playlist editor did not render the isolated track. Visible text: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
        }
        val playbackFuture = MediaController.Builder(
            context,
            SessionToken(context, ComponentName(context, PlaybackService::class.java)),
        ).buildAsync()
        val playback = playbackFuture.get(10, TimeUnit.SECONDS)
        try {
            val originalId = arrayOf<String?>(null)
            val originalWasPlaying = booleanArrayOf(false)
            val originalPosition = longArrayOf(0L)
            val originalRepeat = intArrayOf(Player.REPEAT_MODE_OFF)
            val originalShuffle = booleanArrayOf(false)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                originalId[0] = playback.currentMediaItem?.mediaId
                originalWasPlaying[0] = playback.isPlaying
                originalPosition[0] = playback.currentPosition
                originalRepeat[0] = playback.repeatMode
                originalShuffle[0] = playback.shuffleModeEnabled
            }
            val originalCapturedAtMs = SystemClock.elapsedRealtime()
            assertNotNull("The existing playback queue should still contain the library track before preview", originalId[0])
            onElement { contentDescription == "Preview AVD FastAPI fixture" }.click()
            checkNotNull(device.wait(Until.findObject(By.desc("Stop playlist preview")), 10_000L)) {
                "Preview became active but the editor did not refresh its stop control. Visible text: " +
                    device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
            }.click()
            val deadline = SystemClock.elapsedRealtime() + 10_000L
            var restored = false
            var actualId: String? = null
            var actualPlaying = false
            var actualPosition = 0L
            var actualRepeat = Player.REPEAT_MODE_OFF
            var actualShuffle = false
            var stillPreview = false
            while (!restored && SystemClock.elapsedRealtime() < deadline) {
                device.waitForIdle(100L)
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    actualId = playback.currentMediaItem?.mediaId
                    actualPlaying = playback.isPlaying
                    actualPosition = playback.currentPosition
                    actualRepeat = playback.repeatMode
                    actualShuffle = playback.shuffleModeEnabled
                    stillPreview = PlaybackService.isPlaylistPreview(playback.currentMediaItem)
                    restored = !stillPreview && actualId == originalId[0] && actualPlaying == originalWasPlaying[0] &&
                        actualRepeat == originalRepeat[0] && actualShuffle == originalShuffle[0] &&
                        actualPosition >= originalPosition[0] - 1_000L &&
                        actualPosition <= originalPosition[0] + (SystemClock.elapsedRealtime() - originalCapturedAtMs) + 1_000L
                }
                if (!restored) SystemClock.sleep(50L)
            }
            assertTrue(
                "Stopping preview should restore prior state. expectedId=${originalId[0]}, " +
                    "actualId=$actualId, expectedPlaying=${originalWasPlaying[0]}, " +
                    "actualPlaying=$actualPlaying, expectedPosition=${originalPosition[0]}, " +
                    "actualPosition=$actualPosition, expectedRepeat=${originalRepeat[0]}, " +
                    "actualRepeat=$actualRepeat, expectedShuffle=${originalShuffle[0]}, " +
                    "actualShuffle=$actualShuffle, stillPreview=$stillPreview",
                restored,
            )
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { MediaController.releaseFuture(playbackFuture) }
        }
        onElement { contentDescription == "Open account settings" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Server storage")), 10_000L)) {
            "The Account screen did not show the server storage section"
        }
        val storageDeadline = SystemClock.elapsedRealtime() + 10_000L
        var renderedStorageSummary: String? = null
        while (renderedStorageSummary == null && SystemClock.elapsedRealtime() < storageDeadline) {
            device.waitForIdle(100L)
            renderedStorageSummary = device.findObjects(By.clazz(TextView::class.java))
                .mapNotNull { it.text?.toString() }
                .firstOrNull { it.endsWith(" contributed · no individual limit") }
            if (renderedStorageSummary == null) SystemClock.sleep(50L)
        }
        assertNotNull("The Account screen should render the authenticated storage allowance", renderedStorageSummary)
        device.waitForIdle(5_000L)
        checkNotNull(device.wait(Until.findObject(By.text("Listening statistics")), 10_000L)) {
            "The Account screen did not show Listening statistics"
        }
        onElement { textAsString() == "Listening statistics" }.click()
        onElement { textAsString() == "Listening time per day" }
        onElement { contentDescription?.toString()?.contains("5 sec") == true && contentDescription?.toString()?.contains("listening time") == true }
    }

    @Test
    fun androidAuthenticatesSyncsPlaylistAndDownloadsThroughIsolatedFastApi() {
        val args = InstrumentationRegistry.getArguments()
        val certificateDer = Base64.decode(args.getString("integrationCertificateBase64"), Base64.DEFAULT)
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certificateDer)) as java.security.cert.X509Certificate
        val trustedCertificates = HandshakeCertificates.Builder()
            .addTrustedCertificate(certificate)
            .build()
        val client = ServerApi(context) { builder ->
            builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
        }
        api = client
        client.setServerUrl(args.getString("integrationBaseUrl").orEmpty())

        accountId = client.login(
            args.getString("integrationUsername").orEmpty(),
            args.getString("integrationPassword").orEmpty(),
        )
        assertTrue("FastAPI should return a local account ID", accountId.isNotBlank())
        assertTrue("The encrypted cookie jar should retain the signed-in session",
            client.cookieHeaderFor("${client.serverUrl()}/api/library").startsWith("session="))
        assertTrue("Android device registration should return a revocable ID", client.registerDevice(accountId).isNotBlank())

        val snapshot = client.loadLibrary()
        assertEquals(accountId, snapshot.userId)
        val track = snapshot.tracks.single()
        assertEquals("AVD FastAPI fixture", track.title)
        assertTrue(track.byteSize > 0)
        assertTrue(track.contentSha256.matches(Regex("[a-fA-F0-9]{64}")))

        val storageUsage = client.loadStorageUsage()
        assertEquals("The importing account should receive attribution for its unique audio", track.byteSize, storageUsage.attributedBytes)
        assertTrue("The default account should be unlimited before an administrator configures a quota", storageUsage.unlimited)
        assertEquals("${AndroidUi.bytes(track.byteSize)} contributed · no individual limit", StorageUsagePresentation.summary(storageUsage))

        val playlistId = client.createManualPlaylist("AVD integration playlist")
        client.addTrackToPlaylist(playlistId, track.id)
        val playlistSnapshot = client.loadLibrary()
        val playlist = playlistSnapshot.playlists.single { it.id == playlistId }
        assertEquals(listOf(track.id), playlist.trackIds)

        val store = OfflineStore(context)
        offlineStore = store
        store.setWifiOnly(false)
        store.saveSnapshot(accountId, playlistSnapshot)

        val remoteFileBeforeDownload = store.localFile(accountId, track.id, track.contentSha256, track.byteSize)
        assertEquals("The initial integration stream must use the server before offline sync", null, remoteFileBeforeDownload)
        playAuthorizedRemoteTrackThroughMediaSession(client, store, accountId, track, certificate)

        store.setPlaylistSync(accountId, playlist, true)
        val report = store.syncSelectedPlaylists(client, accountId, playlistSnapshot)
        assertEquals(1, report.downloaded)
        assertTrue("Playlist synchronization should not report transfer errors: ${report.failures}", report.failures.isEmpty())
        assertTrue(store.isPlaylistSyncEnabled(accountId, playlistId))

        val localFile = store.localFile(accountId, track.id, track.contentSha256, track.byteSize)
        assertNotNull("The actual Android offline store should publish the verified file", localFile)
        val bytes = localFile!!.readBytes()
        assertEquals(track.byteSize, bytes.size.toLong())
        val actualHash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(track.contentSha256, actualHash)

        val event = PendingListeningEvent(
            id = UUID.randomUUID().toString().replace("-", ""),
            trackId = track.id,
            listenedMs = 45_000,
            occurredAt = "2026-12-10T12:30:00Z",
            eventType = "played",
        )
        val statsBeforeEvent = client.loadStatistics()
        store.queueListeningEvent(accountId, event.trackId, event.id, event.listenedMs, event.occurredAt, event.eventType)
        val queued = store.pendingEvents(accountId).single { it.id == event.id }
        val acknowledgement = client.syncListeningEvents(listOf(queued))
        assertEquals(setOf(event.id), acknowledgement.accepted)
        assertTrue("A valid offline listening event must not be rejected", acknowledgement.rejected.isEmpty())
        store.removeAcceptedEvents(acknowledgement.accepted)
        assertTrue("Accepted offline listening event should be removed from the Android outbox", store.pendingEvents(accountId).none { it.id == event.id })
        val duplicateAcknowledgement = client.syncListeningEvents(listOf(event))
        assertEquals("The server should idempotently acknowledge a repeated event ID", setOf(event.id), duplicateAcknowledgement.accepted)
        val listeningStats = client.loadStatistics()
        assertEquals("A duplicate event ID must not count twice", statsBeforeEvent.optInt("listening_sessions") + 1, listeningStats.optInt("listening_sessions"))
        assertEquals(statsBeforeEvent.optLong("total_listening_ms") + 45_000L, listeningStats.optLong("total_listening_ms"))

        client.logout()
        assertTrue(client.cookieHeaderFor("${client.serverUrl()}/api/library").isBlank())
        val unauthorizedAfterLogout = runCatching { client.loadLibrary() }.exceptionOrNull()
        assertTrue("Server must reject library access after logout", unauthorizedAfterLogout is IOException)
        assertFalse("Logout should clear the device's saved account", client.savedAccountId().isNotBlank())
    }

    private fun playAuthorizedRemoteTrackThroughMediaSession(
        client: ServerApi,
        store: OfflineStore,
        accountId: String,
        track: Track,
        certificate: java.security.cert.X509Certificate,
    ) {
        val onlyTrustedCertificate = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {
                check(chain.any { it == certificate }) { "Media3 received a certificate other than the isolated FastAPI test certificate." }
            }
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf(certificate)
        }
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(onlyTrustedCertificate), SecureRandom()) }
        val previousSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        HttpsURLConnection.setDefaultSSLSocketFactory(ssl.socketFactory)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        var controller: MediaController? = null
        try {
            controller = future.get(15, TimeUnit.SECONDS)
            val item = PlaybackService.mediaItems(client, store, accountId, listOf(track)).single()
            assertTrue("The test must exercise an HTTPS server stream", item.localConfiguration?.uri?.scheme == "https")
            instrumentation.runOnMainSync {
                controller!!.setMediaItem(item)
                controller!!.prepare()
                controller!!.play()
            }

            val deadline = SystemClock.elapsedRealtime() + 15_000
            var readyAndPlaying = false
            while (SystemClock.elapsedRealtime() < deadline && !readyAndPlaying) {
                instrumentation.runOnMainSync {
                    readyAndPlaying = controller?.playbackState == Player.STATE_READY && controller?.isPlaying == true &&
                        controller?.currentMediaItem?.mediaId == track.id
                }
                if (!readyAndPlaying) SystemClock.sleep(50)
            }
            assertTrue("Media3 must stream the authenticated FastAPI audio URI through the production MediaSession", readyAndPlaying)

            var backgrounded = false
            instrumentation.runOnMainSync { backgrounded = activity.moveTaskToBack(true) }
            assertTrue("The QA app task should move to the background", backgrounded)
            SystemClock.sleep(750)
            var stillPlayingInBackground = false
            instrumentation.runOnMainSync {
                stillPlayingInBackground = controller?.playbackState == Player.STATE_READY && controller?.isPlaying == true &&
                    controller?.currentMediaItem?.mediaId == track.id
            }
            assertTrue("Authenticated server streaming should continue after the app is backgrounded", stillPlayingInBackground)
        } finally {
            controller?.let { player ->
                instrumentation.runOnMainSync {
                    runCatching { player.pause(); player.clearMediaItems() }
                    MediaController.releaseFuture(future)
                }
            }
            HttpsURLConnection.setDefaultSSLSocketFactory(previousSocketFactory)
        }
    }
}
