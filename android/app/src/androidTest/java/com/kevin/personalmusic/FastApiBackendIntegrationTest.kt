package com.kevin.personalmusic

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

/** End-to-end Android -> emulator host bridge -> isolated FastAPI server coverage. */
@RunWith(AndroidJUnit4::class)
class FastApiBackendIntegrationTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }
    private var api: ServerApi? = null
    private var accountId = ""
    private var offlineStore: OfflineStore? = null

    @Before
    fun setUp() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Run with verify_fastapi_android_integration.ps1", args.getString("integrationBaseUrl").orEmpty().isNotBlank())
        clearQaAppState(context)
    }

    @After
    fun tearDown() {
        runCatching { api?.logout() }
        offlineStore?.close()
        clearQaAppState(context)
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

        val playlistId = client.createManualPlaylist("AVD integration playlist")
        client.addTrackToPlaylist(playlistId, track.id)
        val playlistSnapshot = client.loadLibrary()
        val playlist = playlistSnapshot.playlists.single { it.id == playlistId }
        assertEquals(listOf(track.id), playlist.trackIds)

        val store = OfflineStore(context)
        offlineStore = store
        store.setWifiOnly(false)
        store.saveSnapshot(accountId, playlistSnapshot)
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
        store.queueListeningEvent(accountId, event.trackId, event.id, event.listenedMs, event.occurredAt, event.eventType)
        val queued = store.pendingEvents(accountId).single()
        val acknowledgement = client.syncListeningEvents(listOf(queued))
        assertEquals(setOf(event.id), acknowledgement.accepted)
        assertTrue("A valid offline listening event must not be rejected", acknowledgement.rejected.isEmpty())
        store.removeAcceptedEvents(acknowledgement.accepted)
        assertTrue("Accepted offline events should be removed from the Android outbox", store.pendingEvents(accountId).isEmpty())
        val duplicateAcknowledgement = client.syncListeningEvents(listOf(event))
        assertEquals("The server should idempotently acknowledge a repeated event ID", setOf(event.id), duplicateAcknowledgement.accepted)
        val listeningStats = client.loadStatistics()
        assertEquals("A duplicate event ID must not count twice", 1, listeningStats.optInt("listening_sessions"))
        assertEquals(45_000L, listeningStats.optLong("total_listening_ms"))

        client.logout()
        assertTrue(client.cookieHeaderFor("${client.serverUrl()}/api/library").isBlank())
        val unauthorizedAfterLogout = runCatching { client.loadLibrary() }.exceptionOrNull()
        assertTrue("Server must reject library access after logout", unauthorizedAfterLogout is IOException)
        assertFalse("Logout should clear the device's saved account", client.savedAccountId().isNotBlank())
    }
}
