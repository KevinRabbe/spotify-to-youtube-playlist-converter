package com.kevin.personalmusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.mockwebserver.Dispatcher
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ServerApiIntegrationTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }
    private lateinit var server: MockWebServer
    private lateinit var api: ServerApi

    @Before
    fun setUp() {
        clearQaAppState(context)
        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCertificates = HandshakeCertificates.Builder()
            .heldCertificate(certificate)
            .build()
        val trustedCertificates = HandshakeCertificates.Builder()
            .addTrustedCertificate(certificate.certificate)
            .build()
        server = MockWebServer().apply { useHttps(serverCertificates.sslSocketFactory(), false); start() }
        api = ServerApi(context) { builder ->
            builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
        }
        api.setServerUrl(server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        if (::server.isInitialized) server.shutdown()
        if (::api.isInitialized) api.cookieJar.clear()
        clearQaAppState(context)
    }

    @Test
    fun secureLoginCookieAuthorizesLibraryAndResumableAudioDownload() {
        val audio = byteArrayOf(82, 73, 70, 70, 87, 65, 86, 69, 1, 2, 3, 4)
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=synthetic-session; Path=/; Secure; HttpOnly; SameSite=Lax")
                .setBody("{\"user_id\":\"qa-account\"}")
        )
        server.enqueue(MockResponse().setBody("{\"device\":{\"id\":\"fixture-device\"}}"))
        server.enqueue(
            MockResponse().setBody(
                """{"context":{"user_id":"qa-account"},"songs":{"fixture":{"title":"Synthetic HTTPS track","artist":"QA artist","album":"QA album","duration_seconds":1,"content_sha256":"$hash","byte_size":${audio.size}}}}"""
            )
        )
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audio)))

        assertEquals("qa-account", api.login("qa-user", "synthetic-password"))
        assertEquals("session=synthetic-session", api.cookieHeaderFor("${api.serverUrl()}/api/library"))
        assertEquals("fixture-device", api.registerDevice("qa-account"))
        val library = api.loadLibrary()
        assertEquals("qa-account", library.userId)
        assertEquals("Synthetic HTTPS track", library.tracks.single().title)
        assertEquals(hash, library.tracks.single().contentSha256)

        val destination = File(context.cacheDir, "server-api-fixture.part")
        destination.delete()
        try {
            api.downloadTrack(library.tracks.single(), destination)
            assertArrayEquals(audio, destination.readBytes())

            val login = server.takeRequest()
            assertEquals("POST", login.method)
            assertEquals("/auth/login", login.path)
            assertTrue(login.body.readUtf8().contains("synthetic-password"))
            val registration = server.takeRequest()
            assertEquals("POST", registration.method)
            assertEquals("/api/devices", registration.path)
            assertEquals("session=synthetic-session", registration.getHeader("Cookie"))
            val libraryRequest = server.takeRequest()
            assertEquals("/api/library", libraryRequest.path)
            assertEquals("session=synthetic-session", libraryRequest.getHeader("Cookie"))
            val audioRequest = server.takeRequest()
            assertEquals("/library/song/fixture", audioRequest.path)
            assertEquals("session=synthetic-session", audioRequest.getHeader("Cookie"))
            server.enqueue(MockResponse())
            server.enqueue(MockResponse())
            api.logout()
            assertTrue("Logout must clear the encrypted in-app session", api.cookieHeaderFor("${api.serverUrl()}/api/library").isBlank())
            assertTrue(
                "A fresh cookie jar must not recover a signed-out session from disk",
                EncryptedCookieJar(context).cookieHeader("${api.serverUrl()}/api/library".toHttpUrl()).isBlank(),
            )
            assertTrue(api.savedAccountId().isBlank())
            val revokeDevice = server.takeRequest()
            assertEquals("DELETE", revokeDevice.method)
            assertEquals("/api/devices/fixture-device", revokeDevice.path)
            assertEquals("session=synthetic-session", revokeDevice.getHeader("Cookie"))
            val logout = server.takeRequest()
            assertEquals("POST", logout.method)
            assertEquals("/auth/logout", logout.path)
        } finally {
            destination.delete()
        }
    }

    @Test
    fun libraryRemovalUsesAuthenticatedLibraryOnlyMode() {
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=remove-session; Path=/; Secure; HttpOnly")
                .setBody("{\"user_id\":\"qa-account\"}")
        )
        server.enqueue(MockResponse().setBody("{\"ok\":true,\"removed\":1,\"deleted_files\":0,\"missing_files\":0}"))

        assertEquals("qa-account", api.login("qa-user", "synthetic-password"))
        assertEquals(1, api.removeTrackFromLibrary("synthetic-track"))
        server.takeRequest().also { assertEquals("/auth/login", it.path) }
        val removal = server.takeRequest()
        assertEquals("POST", removal.method)
        assertEquals("/api/songs/remove", removal.path)
        assertEquals("session=remove-session", removal.getHeader("Cookie"))
        val payload = org.json.JSONObject(removal.body.readUtf8())
        assertEquals("library_only", payload.getString("mode"))
        assertEquals("synthetic-track", payload.getJSONArray("video_ids").getString(0))
    }

    @Test
    fun storageSummaryUsesAuthenticatedAccountFieldsAndDoesNotExposeAdminBreakdown() {
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=storage-session; Path=/; Secure; HttpOnly")
                .setBody("{\"user_id\":\"storage-account\"}")
        )
        server.enqueue(
            MockResponse().setBody(
                """{"account":{"user_id":"storage-account","attributed_bytes":2097152,"limit_bytes":5242880,"remaining_bytes":3145728,"unlimited":false},"server":{"managed_music_bytes":999999},"accounts":[{"username":"other-user"}]}"""
            )
        )

        assertEquals("storage-account", api.login("storage-user", "synthetic-password"))
        val usage = api.loadStorageUsage()
        assertEquals(2L * 1024 * 1024, usage.attributedBytes)
        assertEquals(5L * 1024 * 1024, usage.limitBytes)
        assertEquals(3L * 1024 * 1024, usage.remainingBytes)
        assertEquals(false, usage.unlimited)

        assertEquals("POST", server.takeRequest().method)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/storage", request.path)
        assertEquals("session=storage-session", request.getHeader("Cookie"))
    }

    @Test
    fun androidResumesATruncatedHttpsTransferAndReassemblesExactContent() {
        val audio = ByteArray(64 * 1024) { index -> (index % 251).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=resume-session; Path=/; Secure; HttpOnly")
                .setBody("{\"user_id\":\"qa-account\"}")
        )
        server.enqueue(
            MockResponse()
                .setBody(okio.Buffer().write(audio))
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )

        assertEquals("qa-account", api.login("qa-user", "synthetic-password"))
        val track = Track("resume-fixture", "Resume fixture", "QA", "QA", 1, "", hash, audio.size.toLong(), false)
        val destination = File(context.cacheDir, "server-api-resume-fixture.part")
        destination.delete()
        try {
            val interrupted = runCatching { api.downloadTrack(track, destination) }.exceptionOrNull()
            assertTrue("A truncated body must fail without discarding its durable prefix: $interrupted", interrupted is IOException)
            val prefix = destination.readBytes()
            val prefixSize = prefix.size
            assertTrue("The interrupted response must persist a non-empty partial file", prefixSize > 0)
            assertTrue("The interrupted response must leave bytes to resume", prefixSize < audio.size)
            assertArrayEquals(audio.copyOfRange(0, prefixSize), prefix)

            server.takeRequest() // login
            val initialRequest = server.takeRequest()
            assertEquals("/library/song/resume-fixture", initialRequest.path)
            assertEquals("session=resume-session", initialRequest.getHeader("Cookie"))
            assertEquals(null, initialRequest.getHeader("Range"))

            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes $prefixSize-${audio.lastIndex}/${audio.size}")
                    .setBody(okio.Buffer().write(audio, prefixSize, audio.size - prefixSize))
            )

            api.downloadTrack(track, destination)
            val complete = destination.readBytes()
            assertArrayEquals(audio, complete)
            assertEquals(hash, MessageDigest.getInstance("SHA-256").digest(complete).joinToString("") { "%02x".format(it) })

            val resumeRequest = server.takeRequest()
            assertEquals("bytes=$prefixSize-", resumeRequest.getHeader("Range"))
            assertEquals("session=resume-session", resumeRequest.getHeader("Cookie"))
        } finally {
            destination.delete()
        }
    }

    @Test
    fun listeningEventAcknowledgementsRetainRejectedEventsAndRetryOnlyThoseIds() {
        val accountId = "qa-listening-sync-account"
        val acceptedId = "a".repeat(32)
        val rejectedId = "b".repeat(32)
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=listening-sync-session; Path=/; Secure; HttpOnly")
                .setBody("{\"user_id\":\"$accountId\"}")
        )
        server.enqueue(MockResponse().setBody("{\"accepted\":[\"$acceptedId\"],\"rejected\":[\"$rejectedId\"]}"))
        server.enqueue(MockResponse().setBody("{\"accepted\":[\"$rejectedId\"],\"rejected\":[]}"))
        assertEquals(accountId, api.login("qa-user", "synthetic-password"))

        val store = OfflineStore(context)
        try {
            store.queueListeningEvent(accountId, "track-played", acceptedId, 12_500, "2026-12-10T12:00:00Z", "played")
            store.queueListeningEvent(accountId, "track-skipped", rejectedId, 3_000, "2026-12-10T12:01:00Z", "skipped")

            val first = api.syncListeningEvents(store.pendingEvents(accountId))
            assertEquals(setOf(acceptedId), first.accepted)
            assertEquals(setOf(rejectedId), first.rejected)
            store.removeAcceptedEvents(first.accepted)
            assertEquals("Only the rejected event should remain queued", listOf(rejectedId), store.pendingEvents(accountId).map { it.id })

            val retry = api.syncListeningEvents(store.pendingEvents(accountId))
            assertEquals(setOf(rejectedId), retry.accepted)
            assertTrue(retry.rejected.isEmpty())
            store.removeAcceptedEvents(retry.accepted)
            assertTrue("Accepted event IDs must be removed after acknowledgement", store.pendingEvents(accountId).isEmpty())

            server.takeRequest().also { assertEquals("/auth/login", it.path) }
            val firstSync = server.takeRequest()
            assertEquals("/api/listening-events", firstSync.path)
            assertEquals("session=listening-sync-session", firstSync.getHeader("Cookie"))
            val firstBody = firstSync.body.readUtf8()
            assertTrue(firstBody.contains(acceptedId))
            assertTrue(firstBody.contains(rejectedId))
            val retrySync = server.takeRequest()
            assertEquals("/api/listening-events", retrySync.path)
            val retryBody = retrySync.body.readUtf8()
            assertTrue("Only the rejected ID should be sent again", retryBody.contains(rejectedId))
            assertTrue("An acknowledged ID must not be sent again", !retryBody.contains(acceptedId))
        } finally {
            store.close()
        }
    }

    @Test
    fun overlappingPlaylistsShareOneBlobUntilTheirLastReferenceIsRemoved() {
        val accountId = "qa-shared-blob-account"
        val audio = ByteArray(32 * 1024) { index -> ((index * 11) % 251).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=shared-blob-session; Path=/; Secure; HttpOnly")
                .setBody("{\"user_id\":\"$accountId\"}")
        )
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audio)))
        assertEquals(accountId, api.login("qa-user", "synthetic-password"))

        val track = Track("shared-blob-fixture", "Shared blob fixture", "QA", "QA", 1, "", hash, audio.size.toLong(), false)
        val firstPlaylist = MusicPlaylist("shared-playlist-a", "Shared playlist A", listOf(track.id), "manual")
        val secondPlaylist = MusicPlaylist("shared-playlist-b", "Shared playlist B", listOf(track.id), "manual")
        val snapshot = LibrarySnapshot(accountId, listOf(track), listOf(firstPlaylist, secondPlaylist))
        val store = OfflineStore(context)
        store.setWifiOnly(false)
        try {
            store.saveSnapshot(accountId, snapshot)
            store.setPlaylistSync(accountId, firstPlaylist, true)
            store.setPlaylistSync(accountId, secondPlaylist, true)

            val report = store.syncSelectedPlaylists(api, accountId, snapshot)
            assertEquals(2, report.downloaded)
            assertTrue("Both playlist references should sync without errors: ${report.failures}", report.failures.isEmpty())
            assertEquals("Only login and one audio transfer should reach the server", 2, server.requestCount)
            val downloadRequest = server.takeRequest()
            assertEquals("/auth/login", downloadRequest.path)
            val audioRequest = server.takeRequest()
            assertEquals("/library/song/${track.id}", audioRequest.path)
            assertEquals("session=shared-blob-session", audioRequest.getHeader("Cookie"))

            val localFile = store.localFile(accountId, track.id, hash, audio.size.toLong())
            assertTrue("Both playlists should reuse the one verified content-addressed file", localFile != null)
            assertArrayEquals(audio, localFile!!.readBytes())
            store.setPlaylistSync(accountId, firstPlaylist, false)
            assertTrue("Removing one playlist must retain the blob while the other still references it",
                store.localFile(accountId, track.id, hash, audio.size.toLong()) != null)

            store.setPlaylistSync(accountId, secondPlaylist, false)
            assertEquals("The final deselection must remove the last offline reference", null,
                store.localFile(accountId, track.id, hash, audio.size.toLong()))
            assertFalse("The content-addressed file should be deleted after its final reference is removed",
                File(context.filesDir, "offline-audio/$hash").exists())
        } finally {
            store.close()
        }
    }

    @Test
    fun deselectingPlaylistWaitsForTransferThenRemovesItsOfflineReference() {
        val accountId = "qa-overlap-account"
        val audio = ByteArray(48 * 1024) { index -> ((index * 7) % 253).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        server.enqueue(
            MockResponse()
                .setHeader("Set-Cookie", "session=overlap-session; Path=/; Secure; HttpOnly")
                .setBody("{\"user_id\":\"$accountId\"}")
        )
        assertEquals(accountId, api.login("qa-user", "synthetic-password"))

        val requestStarted = CountDownLatch(1)
        val allowResponse = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path != "/library/song/overlap-fixture") {
                    return MockResponse().setResponseCode(404)
                }
                requestStarted.countDown()
                if (!allowResponse.await(10, TimeUnit.SECONDS)) {
                    return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
                }
                return MockResponse().setBody(okio.Buffer().write(audio))
            }
        }

        val track = Track("overlap-fixture", "Overlap fixture", "QA", "QA", 1, "", hash, audio.size.toLong(), false)
        val playlist = MusicPlaylist("overlap-playlist", "Overlap playlist", listOf(track.id), "manual")
        val store = OfflineStore(context)
        store.setWifiOnly(false)
        store.saveSnapshot(accountId, LibrarySnapshot(accountId, listOf(track), listOf(playlist)))
        store.setPlaylistSync(accountId, playlist, true)
        val workers = Executors.newFixedThreadPool(2)
        try {
            val sync = workers.submit<PlaylistSyncReport> {
                store.syncSelectedPlaylists(api, accountId, LibrarySnapshot(accountId, listOf(track), listOf(playlist)))
            }
            assertTrue("Sync should reach its in-flight HTTPS transfer", requestStarted.await(5, TimeUnit.SECONDS))

            val disableStarted = CountDownLatch(1)
            val disable = workers.submit {
                disableStarted.countDown()
                store.setPlaylistSync(accountId, playlist, false)
            }
            assertTrue("Playlist deselection task should start", disableStarted.await(2, TimeUnit.SECONDS))
            assertFalse("Deselect must wait while the account sync owns the reference lock", disable.isDone)

            allowResponse.countDown()
            val report = sync.get(10, TimeUnit.SECONDS)
            disable.get(10, TimeUnit.SECONDS)
            assertEquals(1, report.downloaded)
            assertTrue("Transfer should complete without errors: ${report.failures}", report.failures.isEmpty())
            assertFalse("The completed toggle should leave playlist sync disabled", store.isPlaylistSyncEnabled(accountId, playlist.id))
            assertEquals("Deselect should remove the reference after the transfer commits", null,
                store.localFile(accountId, track.id, hash, audio.size.toLong()))
            assertFalse("Unreferenced content should be deleted after deselection", File(context.filesDir, "offline-audio/$hash").exists())
        } finally {
            allowResponse.countDown()
            workers.shutdownNow()
            store.close()
        }
    }
}
