package com.kevin.personalmusic

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import android.app.KeyguardManager
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.common.AudioAttributes
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.onElement
import androidx.test.uiautomator.onElementOrNull
import androidx.test.uiautomator.textAsString
import androidx.test.uiautomator.uiAutomator
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

@RunWith(AndroidJUnit4::class)
class PlaybackServiceIntegrationTest {
    private lateinit var context: Context
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    @Before
    fun connectToTheProductionMediaSessionService() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
            assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS))
        }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync()
        controller = controllerFuture!!.get(15, TimeUnit.SECONDS)
    }

    @After
    fun releaseControllerAndStopPlayback() {
        controller?.let { player ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                runCatching { player.pause(); player.clearMediaItems() }
                MediaController.releaseFuture(controllerFuture!!)
            }
        }
        controller = null
        controllerFuture = null
    }

    @Test
    fun mediaSessionPlaysLocalSyntheticTracksAndHandlesNextOutsideTheActivity() {
        val first = wavFile("session-first.wav", seconds = 2, frequency = 440)
        val second = wavFile("session-second.wav", seconds = 4, frequency = 660)
        val player = requireNotNull(controller)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            player.setMediaItems(listOf(mediaItem("first", "Synthetic first", first), mediaItem("second", "Synthetic second", second)))
            player.prepare()
            player.play()
        }

        await("first synthetic track playing") {
            var ready = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "first"
            }
            ready
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertTrue("MediaSession must expose Next for a two-item queue", player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
            player.seekToNextMediaItem()
        }
        await("second synthetic track playing after MediaSession Next") {
            var ready = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "second"
            }
            ready
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { assertEquals("Synthetic second", player.mediaMetadata.title.toString()) }
    }

    @Test
    fun productionMediaSessionRecoversStreamAfterOneInterruptedHttpResponse() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val oldController = requireNotNull(controller)
        instrumentation.runOnMainSync {
            oldController.pause()
            oldController.clearMediaItems()
            MediaController.releaseFuture(requireNotNull(controllerFuture))
        }
        context.stopService(Intent(context, PlaybackService::class.java))

        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trustedCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val server = MockWebServer()
        val originalSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        val requestCount = AtomicInteger()
        val requests = java.util.Collections.synchronizedList(mutableListOf<RecordedRequest>())
        val audio = wavFile("network-recovery.wav", seconds = 12, frequency = 440).readBytes()
        try {
            server.useHttps(serverCertificates.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    val number = requestCount.incrementAndGet()
                    if (number == 1) {
                        return MockResponse()
                            .setHeader("Content-Type", "audio/wav")
                            .setHeader("Accept-Ranges", "bytes")
                            .setBody(Buffer().write(audio))
                            .throttleBody(16_384, 100, TimeUnit.MILLISECONDS)
                            .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                    }
                    val start = request.getHeader("Range")
                        ?.substringAfter("bytes=")
                        ?.substringBefore('-')
                        ?.toLongOrNull() ?: 0L
                    val safeStart = start.coerceIn(0L, (audio.size - 1).toLong()).toInt()
                    val remaining = audio.copyOfRange(safeStart, audio.size)
                    return MockResponse()
                        .setResponseCode(if (safeStart == 0) 200 else 206)
                        .setHeader("Content-Type", "audio/wav")
                        .setHeader("Accept-Ranges", "bytes")
                        .apply {
                            if (safeStart > 0) setHeader("Content-Range", "bytes $safeStart-${audio.size - 1}/${audio.size}")
                        }
                        .setBody(Buffer().write(remaining))
                }
            }
            server.start()
            HttpsURLConnection.setDefaultSSLSocketFactory(trustedCertificates.sslSocketFactory())
            ServerApiProvider.useTestClientConfigurer { builder ->
                builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
            }
            ServerApi(context).setServerUrl(server.url("/").toString().trimEnd('/'))

            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(context, token).buildAsync()
            controller = controllerFuture!!.get(15, TimeUnit.SECONDS)
            val player = requireNotNull(controller)
            val item = MediaItem.Builder()
                .setMediaId("network-recovery-fixture")
                .setUri(Uri.parse(server.url("library/song/network-recovery-fixture").toString()))
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Network recovery fixture").setArtist("Instrumentation Fixture").build())
                .build()
            val playbackError = AtomicReference<Throwable?>()
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    playbackError.set(error)
                }
            })
            val maximumRecoveredPosition = java.util.concurrent.atomic.AtomicLong(0L)
            instrumentation.runOnMainSync {
                CrossfadeSettingsStore.write(context, 0)
                player.setMediaItem(item)
                player.prepare()
                player.play()
            }

            await("production MediaSession recovers after a truncated HTTPS response") {
                var recovered = false
                instrumentation.runOnMainSync {
                    val position = player.currentPosition
                    recovered = player.currentMediaItem?.mediaId == "network-recovery-fixture" &&
                        player.playbackState == Player.STATE_READY && player.isPlaying && position >= 1_000L
                    if (recovered) maximumRecoveredPosition.accumulateAndGet(position, ::maxOf)
                }
                recovered && requestCount.get() >= 2
            }
            var recoveredTrackId: String? = null
            instrumentation.runOnMainSync {
                recoveredTrackId = player.currentMediaItem?.mediaId
            }
            val observedRequests = synchronized(requests) { requests.toList() }
            val resumedRangeStart = observedRequests.drop(1).firstOrNull()?.getHeader("Range")
                ?.substringAfter("bytes=")?.substringBefore('-')?.toLongOrNull()
            assertTrue("The controlled server must observe a retry after the first interrupted response", requestCount.get() >= 2)
            assertTrue(
                "Media3 must resume the interrupted stream at a byte offset instead of restarting from zero. " +
                    "Observed ranges=${observedRequests.map { it.getHeader("Range") }}",
                resumedRangeStart != null && resumedRangeStart > 0L,
            )
            assertEquals("The active queue item must remain the same after recovery", "network-recovery-fixture", recoveredTrackId)
            assertTrue(
                "The recovered track must advance beyond its initial position; observed ${maximumRecoveredPosition.get()} ms",
                maximumRecoveredPosition.get() >= 1_000L,
            )
            assertEquals("Media3 should recover the transient interruption without a fatal playback error", null, playbackError.get())
        } finally {
            ServerApiProvider.useTestClientConfigurer(null)
            HttpsURLConnection.setDefaultSSLSocketFactory(originalSocketFactory)
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun playlistPreviewRestoresQueuePositionAndModesWithoutRecordingPreview() {
        val player = requireNotNull(controller)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val previousCrossfade = CrossfadeSettingsStore.read(context)
        CrossfadeSettingsStore.write(context, 0)
        val first = wavFile("preview-queue-first.wav", seconds = 8, frequency = 440)
        val second = wavFile("preview-queue-second.wav", seconds = 8, frequency = 660)
        val preview = wavFile("preview-sample.wav", seconds = 2, frequency = 550)
        val alternatePreview = wavFile("preview-alternate.wav", seconds = 2, frequency = 770)
        val previewItem = mediaItem("preview-sample", "Preview sample", preview)
        val alternatePreviewItem = mediaItem("preview-alternate", "Alternate preview", alternatePreview)
        val accountId = "playlist-preview-fixture"
        context.getSharedPreferences("device_state", Context.MODE_PRIVATE).edit().putString("account_id", accountId).commit()
        try {
            instrumentation.runOnMainSync {
                player.setMediaItems(listOf(mediaItem("preview-first", "Queue first", first), mediaItem("preview-second", "Queue second", second)))
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.shuffleModeEnabled = true
                player.prepare()
                player.play()
            }
            await("original queue starts before preview") {
                var ready = false
                instrumentation.runOnMainSync { ready = player.playbackState == Player.STATE_READY && player.isPlaying }
                ready
            }

            val originalIds = mutableListOf<String>()
            val originalIndex = intArrayOf(-1)
            val originalPosition = longArrayOf(0L)
            instrumentation.runOnMainSync {
                originalIds += (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
                originalIndex[0] = player.currentMediaItemIndex
                originalPosition[0] = player.currentPosition
                assertTrue("A playing MediaSession should be saved before preview", player.isPlaying)
                assertTrue("Preview should take over the production MediaSession", PlaybackService.startPlaylistPreview(previewItem))
            }
            await("preview item becomes the active MediaSession item") {
                var active = false
                instrumentation.runOnMainSync {
                    active = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        PlaybackService.isPlaylistPreview(player.currentMediaItem) && player.currentMediaItem?.mediaId == "preview-sample"
                }
                active
            }
            instrumentation.runOnMainSync {
                assertEquals("Preview runs as a one-item temporary queue", 1, player.mediaItemCount)
                assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
                assertTrue("Preview must not inherit queue shuffle", !player.shuffleModeEnabled)
                assertTrue("Stop preview should restore the saved queue", PlaybackService.stopPlaylistPreview())
            }
            await("manual stop restores the original playing queue") {
                var restored = false
                instrumentation.runOnMainSync {
                    restored = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        !PlaybackService.isPlaylistPreview(player.currentMediaItem) && player.mediaItemCount == originalIds.size
                }
                restored
            }
            instrumentation.runOnMainSync {
                assertEquals(originalIds, (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
                assertEquals(originalIndex[0], player.currentMediaItemIndex)
                assertTrue("Restored position should match the saved position", kotlin.math.abs(player.currentPosition - originalPosition[0]) < 1_000L)
                assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
                assertTrue("Original shuffle mode should be restored", player.shuffleModeEnabled)
                assertTrue(PlaybackService.startPlaylistPreview(previewItem))
            }
            await("second preview starts for automatic-end recovery") {
                var active = false
                instrumentation.runOnMainSync {
                    active = player.isPlaying && PlaybackService.isPlaylistPreview(player.currentMediaItem)
                }
                active
            }
            await("preview end restores and resumes the original queue", timeoutMs = 8_000L) {
                var restored = false
                instrumentation.runOnMainSync {
                    restored = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        !PlaybackService.isPlaylistPreview(player.currentMediaItem) && player.mediaItemCount == originalIds.size
                }
                restored
            }

            val pausedPosition = longArrayOf(0L)
            instrumentation.runOnMainSync {
                player.pause()
                pausedPosition[0] = player.currentPosition
                assertTrue("The original queue should remain loaded after preview-end recovery", player.mediaItemCount == originalIds.size)
            }
            await("original queue pauses before the next preview") {
                var paused = false
                instrumentation.runOnMainSync { paused = !player.isPlaying && player.mediaItemCount == originalIds.size }
                paused
            }
            instrumentation.runOnMainSync {
                assertTrue("A paused original queue can be previewed", PlaybackService.startPlaylistPreview(previewItem))
            }
            await("paused-session preview starts", timeoutMs = 10_000L) {
                var active = false
                instrumentation.runOnMainSync { active = player.isPlaying && PlaybackService.isPlaylistPreview(player.currentMediaItem) }
                active
            }
            instrumentation.runOnMainSync {
                assertTrue("Switching preview tracks must reuse the original session snapshot", PlaybackService.startPlaylistPreview(alternatePreviewItem))
            }
            await("alternate preview replaces only the preview item") {
                var active = false
                instrumentation.runOnMainSync {
                    active = player.isPlaying && player.currentMediaItem?.mediaId == "preview-alternate" &&
                        PlaybackService.isPlaylistPreview(player.currentMediaItem) && player.mediaItemCount == 1
                }
                active
            }
            instrumentation.runOnMainSync { assertTrue(PlaybackService.stopPlaylistPreview()) }
            await("manual stop restores the previously paused queue") {
                var restored = false
                instrumentation.runOnMainSync {
                    restored = !player.isPlaying && !PlaybackService.isPlaylistPreview(player.currentMediaItem) &&
                        player.mediaItemCount == originalIds.size
                }
                restored
            }
            instrumentation.runOnMainSync {
                assertEquals(originalIds, (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
                assertEquals(originalIndex[0], player.currentMediaItemIndex)
                assertTrue("Paused queue position should be restored", kotlin.math.abs(player.currentPosition - pausedPosition[0]) < 1_000L)
                assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
                assertTrue(player.shuffleModeEnabled)
            }

            val store = OfflineStore(context)
            try {
                assertTrue("Preview audio must not create listening events", store.pendingEvents(accountId).none { it.trackId in setOf("preview-sample", "preview-alternate") })
            } finally { store.close() }
        } finally {
            CrossfadeSettingsStore.write(context, previousCrossfade)
        }
    }

    @Test
    fun playbackServiceIgnoresTheRetiredInAppVolume() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            MediaController.releaseFuture(requireNotNull(controllerFuture))
        }
        controller = null
        controllerFuture = null
        context.stopService(Intent(context, PlaybackService::class.java))
        // Older versions saved an in-app volume that would silently cap the phone's volume.
        context.getSharedPreferences(AudioSettingsStore.PREFERENCES, Context.MODE_PRIVATE).edit()
            .putFloat("playback_volume", 0.42f).commit()

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync()
        controller = requireNotNull(controllerFuture).get(15, TimeUnit.SECONDS)
        val playerGain = floatArrayOf(-1f)
        instrumentation.runOnMainSync { playerGain[0] = requireNotNull(controller).volume }

        assertEquals("Only the phone's media volume may control loudness", 1f, playerGain[0], 0.001f)
    }

    @Test
    fun mediaSessionAdvancesAutomaticallyWhenASyntheticTrackEnds() {
        val first = wavFile("natural-first.wav", seconds = 1, frequency = 330)
        val second = wavFile("natural-second.wav", seconds = 5, frequency = 550)
        val player = requireNotNull(controller)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            player.setMediaItems(listOf(mediaItem("natural-first", "Natural first", first), mediaItem("natural-second", "Natural second", second)))
            player.prepare()
            player.play()
        }

        await("natural transition to the second synthetic track") {
            var ready = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "natural-second"
            }
            ready
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { assertEquals("Natural second", player.mediaMetadata.title.toString()) }
    }

    @Test
    fun configuredCrossfadeOverlapsTracksAndTransfersTheMediaSessionAtFullVolume() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val previousDuration = CrossfadeSettingsStore.read(context)
        val first = wavFile("crossfade-first.wav", seconds = 8, frequency = 440)
        val second = wavFile("crossfade-second.wav", seconds = 8, frequency = 660)
        val third = wavFile("crossfade-third.wav", seconds = 8, frequency = 550)
        val player = requireNotNull(controller)
        val normalVolume = 1f
        val observedFade = AtomicBoolean(false)
        val expectedNextId = java.util.concurrent.atomic.AtomicReference("")
        val listener = object : Player.Listener {
            override fun onVolumeChanged(volume: Float) {
                if (volume < normalVolume * 0.9f) observedFade.set(true)
            }
        }
        try {
            instrumentation.runOnMainSync {
                player.addListener(listener)
                CrossfadeSettingsStore.write(context, 2_000)
                player.setMediaItems(listOf(
                    mediaItem("crossfade-first", "Crossfade first", first),
                    mediaItem("crossfade-second", "Crossfade second", second),
                    mediaItem("crossfade-third", "Crossfade third", third),
                ))
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.shuffleModeEnabled = true
                player.prepare()
                player.play()
            }

            await("crossfade first track playing") {
                var ready = false
                instrumentation.runOnMainSync {
                    ready = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        player.currentMediaItem?.mediaId == "crossfade-first" &&
                        player.repeatMode == Player.REPEAT_MODE_ALL && player.shuffleModeEnabled
                    if (ready) expectedNextId.set(player.getMediaItemAt(player.nextMediaItemIndex).mediaId)
                }
                ready
            }
            await("crossfade to second track with overlap", timeoutMs = 14_000) {
                var handedOff = false
                instrumentation.runOnMainSync {
                    handedOff = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        player.currentMediaItem?.mediaId == expectedNextId.get() && player.currentPosition >= 1_000L
                }
                handedOff
            }
            assertTrue("MediaSession player volume should expose the outgoing fade before handoff", observedFade.get())
            instrumentation.runOnMainSync {
                assertEquals("Incoming player should return to full gain", normalVolume, player.volume, 0.02f)
                assertEquals("Crossfade must preserve repeat mode", Player.REPEAT_MODE_ALL, player.repeatMode)
                assertTrue("Crossfade must preserve shuffle mode", player.shuffleModeEnabled)
            }
        } finally {
            instrumentation.runOnMainSync {
                player.removeListener(listener)
                CrossfadeSettingsStore.write(context, previousDuration)
            }
        }
    }

    @Test
    fun configuredCrossfadePreloadsAndHandsOffHttpsStreamedTracks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val previousDuration = CrossfadeSettingsStore.read(context)
        val oldController = requireNotNull(controller)
        instrumentation.runOnMainSync {
            oldController.pause()
            oldController.clearMediaItems()
            MediaController.releaseFuture(requireNotNull(controllerFuture))
        }
        controller = null
        controllerFuture = null
        context.stopService(Intent(context, PlaybackService::class.java))

        val certificate = HeldCertificate.Builder()
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trustedCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val server = MockWebServer()
        val originalSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        val requests = java.util.Collections.synchronizedList(mutableListOf<RecordedRequest>())
        val trackBytes = mapOf(
            "stream-crossfade-first" to wavFile("stream-crossfade-first.wav", seconds = 6, frequency = 440).readBytes(),
            "stream-crossfade-second" to wavFile("stream-crossfade-second.wav", seconds = 6, frequency = 660).readBytes(),
            "stream-crossfade-third" to wavFile("stream-crossfade-third.wav", seconds = 6, frequency = 550).readBytes(),
        )
        try {
            server.useHttps(serverCertificates.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    val trackId = request.path.orEmpty().substringAfterLast('/')
                    val body = trackBytes[trackId] ?: return MockResponse().setResponseCode(404)
                    return MockResponse()
                        .setHeader("Content-Type", "audio/wav")
                        .setHeader("Accept-Ranges", "bytes")
                        .setBody(Buffer().write(body))
                }
            }
            server.start()
            HttpsURLConnection.setDefaultSSLSocketFactory(trustedCertificates.sslSocketFactory())
            ServerApiProvider.useTestClientConfigurer { builder ->
                builder.sslSocketFactory(trustedCertificates.sslSocketFactory(), trustedCertificates.trustManager)
            }
            ServerApi(context).setServerUrl(server.url("/").toString().trimEnd('/'))
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(context, token).buildAsync()
            controller = controllerFuture!!.get(15, TimeUnit.SECONDS)
            val player = requireNotNull(controller)
            val streamedItems = trackBytes.keys.map { trackId ->
                MediaItem.Builder()
                    .setMediaId(trackId)
                    .setUri(Uri.parse(server.url("library/song/$trackId").toString()))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(trackId).setArtist("HTTPS crossfade fixture").build())
                    .build()
            }
            val normalVolume = 1f
            val observedFade = AtomicBoolean(false)
            val expectedNextId = java.util.concurrent.atomic.AtomicReference("")
            val listener = object : Player.Listener {
                override fun onVolumeChanged(volume: Float) {
                    if (volume < normalVolume * 0.9f) observedFade.set(true)
                }
            }
            instrumentation.runOnMainSync {
                player.addListener(listener)
                CrossfadeSettingsStore.write(context, 1_000)
                player.setMediaItems(streamedItems)
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.shuffleModeEnabled = true
                player.prepare()
                player.play()
            }
            await("first HTTPS track starts for crossfade") {
                var started = false
                instrumentation.runOnMainSync {
                    started = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        player.currentMediaItem?.mediaId == streamedItems[0].mediaId
                    if (started) expectedNextId.set(player.getMediaItemAt(player.nextMediaItemIndex).mediaId)
                }
                started
            }
            await("Media3 crossfade hands the MediaSession from the HTTPS stream to its preloaded successor", timeoutMs = 20_000L) {
                var handedOff = false
                instrumentation.runOnMainSync {
                    handedOff = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        player.currentMediaItem?.mediaId == expectedNextId.get() && player.currentPosition >= 750L
                }
                handedOff
            }
            val requestedTracks = synchronized(requests) { requests.mapNotNull { it.path?.substringAfterLast('/') }.toSet() }
            assertTrue("The outgoing HTTPS stream must fade before handoff", observedFade.get())
            assertTrue("The standby player must fetch the next HTTPS track before handoff; requests=$requestedTracks",
                requestedTracks.contains(streamedItems[0].mediaId) && requestedTracks.contains(expectedNextId.get()))
            instrumentation.runOnMainSync {
                assertEquals("Incoming HTTPS player returns to full gain", normalVolume, player.volume, 0.02f)
                assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
                assertTrue(player.shuffleModeEnabled)
            }
            instrumentation.runOnMainSync { player.removeListener(listener) }
        } finally {
            instrumentation.runOnMainSync {
                controller?.pause()
                CrossfadeSettingsStore.write(context, previousDuration)
            }
            ServerApiProvider.useTestClientConfigurer(null)
            HttpsURLConnection.setDefaultSSLSocketFactory(originalSocketFactory)
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun preparedLocalPlaylistTransitionsWithoutReturningToBuffering() {
        val first = wavFile("gapless-first.wav", seconds = 1, frequency = 440)
        val second = wavFile("gapless-second.wav", seconds = 5, frequency = 440)
        val player = requireNotNull(controller)
        val measuring = AtomicBoolean(false)
        val bufferingAfterFirstReady = AtomicInteger(0)
        val secondTransitions = AtomicInteger(0)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (measuring.get() && playbackState == Player.STATE_BUFFERING) {
                        bufferingAfterFirstReady.incrementAndGet()
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (mediaItem?.mediaId == "gapless-second") secondTransitions.incrementAndGet()
                }
            })
            player.setMediaItems(listOf(mediaItem("gapless-first", "Gapless first", first), mediaItem("gapless-second", "Gapless second", second)))
            player.prepare()
            player.play()
        }

        await("first playlist item playing") {
            var ready = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "gapless-first"
                if (ready) measuring.set(true)
            }
            ready
        }
        await("second playlist item playing without a buffering state", timeoutMs = 10_000) {
            var ready = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "gapless-second"
            }
            ready
        }

        assertEquals("The playlist should transition once to the second item", 1, secondTransitions.get())
        assertEquals("A prepared local playlist should not return to BUFFERING at its natural transition", 0, bufferingAfterFirstReady.get())
    }

    @UnstableApi
    @Test
    fun localPlaylistTransitionEmitsContiguousDecodedPcm() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = CapturingPcmProcessor()
        val player = ExoPlayer.Builder(context)
            .setLooper(Looper.getMainLooper())
            .setRenderersFactory(PlaybackRenderersFactory(context, arrayOf(capture)))
            .build()
        val first = wavFile("signal-first.wav", seconds = 2, frequency = 440)
        val second = wavFile("signal-second.wav", seconds = 2, frequency = 660)
        val ended = AtomicBoolean(false)
        val playbackError = java.util.concurrent.atomic.AtomicReference<String?>(null)
        try {
            instrumentation.runOnMainSync {
                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) ended.set(true)
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        playbackError.set(error.errorCodeName)
                    }
                })
                player.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                    false,
                )
                player.setMediaItems(listOf(mediaItem("signal-first", "440 Hz", first), mediaItem("signal-second", "660 Hz", second)))
                player.prepare()
                player.play()
            }
            await("both generated PCM tracks to finish or fail") { ended.get() || playbackError.get() != null }
            assertEquals("Media3 should decode both generated tracks", null, playbackError.get())

            val samples = capture.samples()
            assertEquals("The capture processor should receive 16 kHz PCM", 16_000, capture.sampleRate)
            assertEquals("The synthetic source is mono", 1, capture.channelCount)
            assertTrue("The processor should observe decoded audio from both tracks", samples.size >= capture.sampleRate * 3)
            val boundary = findToneBoundary(samples, capture.sampleRate, 440.0, 660.0)
            assertTrue("The 660 Hz track should follow near the two-second boundary: $boundary", boundary in (capture.sampleRate * 185 / 100)..(capture.sampleRate * 215 / 100))
            val radius = capture.sampleRate / 10
            val windowSize = capture.sampleRate / 100
            val quietWindows = ((boundary - radius).coerceAtLeast(0) until (boundary + radius).coerceAtMost(samples.size - windowSize) step windowSize)
                .count { start -> rms(samples, start, windowSize) < 2_500.0 }
            assertEquals("Decoded PCM around the natural transition should contain no silent windows", 0, quietWindows)
        } finally {
            instrumentation.runOnMainSync { runCatching { player.pause(); player.release() } }
        }
    }

    @UnstableApi
    @Test
    fun enabledLoudnessNormalizationBalancesQuietAndLoudDecodedTracks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = CapturingPcmProcessor()
        val normalizer = LoudnessNormalizationAudioProcessor(enabled = true)
        val player = ExoPlayer.Builder(context)
            .setLooper(Looper.getMainLooper())
            .setRenderersFactory(PlaybackRenderersFactory(context, arrayOf(normalizer, capture)))
            .build()
        val quiet = wavFile("normalize-quiet.wav", seconds = 2, frequency = 440, amplitude = 0.04)
        val loud = wavFile("normalize-loud.wav", seconds = 2, frequency = 660, amplitude = 0.2)
        val ended = AtomicBoolean(false)
        val playbackError = java.util.concurrent.atomic.AtomicReference<String?>(null)
        try {
            instrumentation.runOnMainSync {
                player.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        normalizer.resetTrack()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) ended.set(true)
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        playbackError.set(error.errorCodeName)
                    }
                })
                player.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                    false,
                )
                player.setMediaItems(listOf(mediaItem("normalize-quiet", "Quiet", quiet), mediaItem("normalize-loud", "Loud", loud)))
                player.prepare()
                player.play()
            }
            await("normalized synthetic tracks to finish or fail") { ended.get() || playbackError.get() != null }
            assertEquals("Media3 should decode both normalization fixtures", null, playbackError.get())

            val samples = capture.samples()
            val boundary = findToneBoundary(samples, capture.sampleRate, 440.0, 660.0)
            assertTrue("The loud track should follow near the two-second boundary: $boundary", boundary in (capture.sampleRate * 185 / 100)..(capture.sampleRate * 215 / 100))
            val windowSize = capture.sampleRate * 4 / 10
            val quietRms = rms(samples, capture.sampleRate * 8 / 10, windowSize)
            val loudRms = rms(samples, boundary + capture.sampleRate * 8 / 10, windowSize)
            val ratio = quietRms / loudRms
            assertTrue("Normalization should bring quiet/loud decoded RMS closer (quiet=$quietRms loud=$loudRms ratio=$ratio)", ratio in 0.70..1.30)
        } finally {
            instrumentation.runOnMainSync { runCatching { player.pause(); player.release() } }
        }
    }

    @UnstableApi
    @Test
    fun equalizerChangesConfiguredToneInDecodedPcm() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = CapturingPcmProcessor()
        val equalizer = EqualizerAudioProcessor(EqualizerSettings(enabled = true, levelsMillibels = listOf(1_200, 0, 0, 0, 0)))
        val player = ExoPlayer.Builder(context)
            .setLooper(Looper.getMainLooper())
            .setRenderersFactory(PlaybackRenderersFactory(context, arrayOf(equalizer, capture)))
            .build()
        val bassTone = wavFile("equalizer-bass-tone.wav", seconds = 2, frequency = 60)
        val midTone = wavFile("equalizer-mid-tone.wav", seconds = 2, frequency = 1_000)
        val ended = AtomicBoolean(false)
        val playbackError = java.util.concurrent.atomic.AtomicReference<String?>(null)
        try {
            instrumentation.runOnMainSync {
                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) ended.set(true)
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        playbackError.set(error.errorCodeName)
                    }
                })
                player.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                    false,
                )
                player.setMediaItems(listOf(mediaItem("eq-bass", "Bass tone", bassTone), mediaItem("eq-mid", "Mid tone", midTone)))
                player.prepare()
                player.play()
            }
            await("equalized synthetic WAVs to finish or fail") { ended.get() || playbackError.get() != null }
            assertEquals("Media3 should decode both equalizer fixtures", null, playbackError.get())

            val samples = capture.samples()
            val boundary = findToneBoundary(samples, capture.sampleRate, 60.0, 1_000.0)
            assertTrue("Mid-band fixture should follow at the expected track boundary: $boundary", boundary in (capture.sampleRate * 185 / 100)..(capture.sampleRate * 215 / 100))
            val window = capture.sampleRate / 2
            val bassRms = rms(samples, capture.sampleRate / 2, window)
            val midRms = rms(samples, boundary + capture.sampleRate / 2, window)
            val ratio = bassRms / midRms
            assertTrue("The configured bass filter should measurably change the decoded PCM spectrum (bass=$bassRms mid=$midRms ratio=$ratio)", ratio > 2.5)
        } finally {
            instrumentation.runOnMainSync { runCatching { player.pause(); player.release() } }
        }
    }

    @Test
    fun activeMediaSessionPublishesTransportControlsInTheSystemNotificationShade() {
        val first = wavFile("notification-first.wav", seconds = 20, frequency = 440)
        val second = wavFile("notification-second.wav", seconds = 20, frequency = 660)
        val player = requireNotNull(controller)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            player.setMediaItems(listOf(mediaItem("notification-first", "Notification fixture", first), mediaItem("notification-second", "Next fixture", second)))
            player.prepare()
            player.play()
        }
        await("notification fixture playing") {
            var ready = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "notification-first"
            }
            ready
        }

        uiAutomator {
            device.pressHome()
            device.openNotification()
            onElement { textAsString() == "Notification fixture" }
            onElement { contentDescription == "Pause" || textAsString() == "Pause" }
            val nextControl = onElementOrNull { contentDescription == "Next track" || textAsString() == "Next" }
            assertNotNull("Next control missing from notification UI: ${accessibilitySummary(activeWindowRoot())}", nextControl)
            nextControl!!.click()
        }
        await("notification Next command advances and keeps playback active") {
            var advanced = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                advanced = player.playbackState == Player.STATE_READY && player.isPlaying &&
                    player.currentMediaItem?.mediaId == "notification-second"
            }
            advanced
        }
    }

    @Test
    fun activeMediaSessionPublishesControlsOnTheSwipeLockScreen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val secureLockScreen = context.getSystemService(KeyguardManager::class.java).isKeyguardSecure
        assumeFalse("Automated lock-screen interaction must not attempt to unlock a credential-protected emulator", secureLockScreen)
        val originalLockScreenDisabled = shell("cmd lock_settings get-disabled").trim() == "true"
        if (originalLockScreenDisabled) shell("cmd lock_settings set-disabled false")
        try {
            val first = wavFile("lockscreen-first.wav", seconds = 20, frequency = 440)
            val second = wavFile("lockscreen-second.wav", seconds = 20, frequency = 660)
            val player = requireNotNull(controller)
            instrumentation.runOnMainSync {
                player.setMediaItems(listOf(mediaItem("lockscreen-first", "Lock screen fixture", first), mediaItem("lockscreen-second", "Lock next fixture", second)))
                player.prepare()
                player.play()
            }
            await("lock-screen fixture playing") {
                var ready = false
                instrumentation.runOnMainSync {
                    ready = player.playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId == "lockscreen-first"
                }
                ready
            }

            uiAutomator {
                device.sleep()
                device.wakeUp()
                onElement { textAsString() == "Lock screen fixture" }
                onElement { contentDescription == "Pause" || textAsString() == "Pause" }
                onElement { contentDescription == "Next track" || textAsString() == "Next" }.click()
            }
            await("lock-screen Next command advances and keeps playback active") {
                var advanced = false
                instrumentation.runOnMainSync {
                    advanced = player.playbackState == Player.STATE_READY && player.isPlaying &&
                        player.currentMediaItem?.mediaId == "lockscreen-second"
                }
                advanced
            }
            uiAutomator {
                device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5, device.displayWidth / 2, device.displayHeight / 5, 24)
                device.pressHome()
            }
        } finally {
            if (originalLockScreenDisabled) shell("cmd lock_settings set-disabled true")
        }
    }

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private fun accessibilitySummary(root: AccessibilityNodeInfo): String {
        val labels = mutableListOf<String>()
        fun visit(node: AccessibilityNodeInfo) {
            val text = node.text?.toString().orEmpty()
            val description = node.contentDescription?.toString().orEmpty()
            if (text.isNotBlank() || description.isNotBlank()) {
                labels += "${node.className}: text='$text' description='$description'"
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
        }
        visit(root)
        return labels.joinToString(" | ")
    }

    private fun mediaItem(id: String, title: String, file: File) = MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.fromFile(file))
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist("Instrumentation Fixture").build())
        .build()

    private fun wavFile(name: String, seconds: Int, frequency: Int, amplitude: Double = 0.2): File {
        val sampleRate = 16_000
        val sampleCount = sampleRate * seconds
        val dataBytes = sampleCount * 2
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataBytes)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 2)
        buffer.putShort(2)
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataBytes)
        repeat(sampleCount) { index ->
            val phase = 2.0 * Math.PI * frequency * index / sampleRate
            buffer.putShort((Math.sin(phase) * Short.MAX_VALUE * amplitude).toInt().toShort())
        }
        val file = File(context.cacheDir, name)
        file.writeBytes(buffer.array())
        return file
    }

    private fun findToneBoundary(samples: ShortArray, sampleRate: Int, firstHz: Double, secondHz: Double): Int {
        val window = sampleRate / 20
        val step = sampleRate / 50
        var index = sampleRate / 4
        while (index + window < samples.size) {
            if (tonePower(samples, index, window, sampleRate, secondHz) > tonePower(samples, index, window, sampleRate, firstHz) * 1.2) return index
            index += step
        }
        return -1
    }

    private fun tonePower(samples: ShortArray, start: Int, length: Int, sampleRate: Int, frequency: Double): Double {
        val coefficient = 2.0 * kotlin.math.cos(2.0 * Math.PI * frequency / sampleRate)
        var previous = 0.0
        var previousPrevious = 0.0
        for (index in start until start + length) {
            val current = samples[index].toDouble() + coefficient * previous - previousPrevious
            previousPrevious = previous
            previous = current
        }
        return previous * previous + previousPrevious * previousPrevious - coefficient * previous * previousPrevious
    }

    private fun rms(samples: ShortArray, start: Int, length: Int): Double {
        var sum = 0.0
        for (index in start until start + length) {
            val sample = samples[index].toDouble()
            sum += sample * sample
        }
        return kotlin.math.sqrt(sum / length)
    }

    private class CapturingPcmProcessor : AudioProcessor {
        @Volatile var sampleRate = 0
        @Volatile var channelCount = 0
        private val chunks = mutableListOf<ShortArray>()
        private val emptyBuffer = java.nio.ByteBuffer.allocateDirect(0).order(java.nio.ByteOrder.nativeOrder())
        private var configuredFormat = AudioFormat.NOT_SET
        private var outputBuffer = emptyBuffer
        private var inputEnded = false

        override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
            sampleRate = inputAudioFormat.sampleRate
            channelCount = inputAudioFormat.channelCount
            configuredFormat = inputAudioFormat
            return inputAudioFormat
        }

        override fun isActive(): Boolean = configuredFormat != AudioFormat.NOT_SET

        override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
            check(!outputBuffer.hasRemaining()) { "Media3 must drain captured PCM before queuing more" }
            val copy = inputBuffer.duplicate().order(java.nio.ByteOrder.nativeOrder())
            val samples = ShortArray(copy.remaining() / Short.SIZE_BYTES)
            copy.asShortBuffer().get(samples)
            synchronized(chunks) { chunks += samples }
            val output = java.nio.ByteBuffer.allocateDirect(inputBuffer.remaining()).order(java.nio.ByteOrder.nativeOrder())
            output.put(inputBuffer.duplicate())
            output.flip()
            outputBuffer = output
            inputBuffer.position(inputBuffer.limit())
        }

        override fun queueEndOfStream() { inputEnded = true }
        override fun getOutput(): java.nio.ByteBuffer = outputBuffer.also { outputBuffer = emptyBuffer }
        override fun isEnded(): Boolean = inputEnded && !outputBuffer.hasRemaining()
        @Suppress("OVERRIDE_DEPRECATION")
        override fun flush() { outputBuffer = emptyBuffer; inputEnded = false }
        override fun reset() { flush(); configuredFormat = AudioFormat.NOT_SET; sampleRate = 0; channelCount = 0 }

        fun samples(): ShortArray = synchronized(chunks) { chunks.flatMap { it.asIterable() }.toShortArray() }
    }

    private fun await(description: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(50)
        }
        assertTrue("Timed out waiting for $description", condition())
    }
}
