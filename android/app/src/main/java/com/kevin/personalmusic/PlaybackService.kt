package com.kevin.personalmusic

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.Equalizer
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.SessionResult
import java.time.Instant
import java.util.UUID

@UnstableApi
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var player: ExoPlayer? = null
    private lateinit var offlineStore: OfflineStore
    private lateinit var api: ServerApi
    private var listeningTrackId = ""
    private var listeningMs = 0L
    private var listeningDurationMs = 0L
    private var listeningEventType = "played"
    private var segmentStartedAt = 0L
    private var listeningEventId = ""
    private var listeningOccurredAt = ""
    private lateinit var equalizerController: SessionEqualizerController
    private val audioPreferences by lazy { getSharedPreferences("playback_audio", MODE_PRIVATE) }
    private val audioPreferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == AudioSettingsStore.SETTINGS_KEY && ::equalizerController.isInitialized) {
            if (!equalizerController.updateSettings(AudioSettingsStore.read(this))) {
                Log.w(TAG, "Could not apply saved equalizer settings to audio session $currentAudioSessionId")
            }
        }
    }
    private var currentAudioSessionId = 0

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "service created")
        api = ServerApi(applicationContext)
        offlineStore = OfflineStore(applicationContext)
        equalizerController = SessionEqualizerController { sessionId -> AndroidSessionEqualizer(Equalizer(0, sessionId)) }
        equalizerController.updateSettings(AudioSettingsStore.read(this))
        audioPreferences.registerOnSharedPreferenceChangeListener(audioPreferencesListener)
        val httpFactory = DefaultHttpDataSource.Factory().setUserAgent("PersonalMusicAndroid/0.1.0")
        val defaultDataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val dataSourceFactory = ResolvingDataSource.Factory(defaultDataSourceFactory) { dataSpec ->
            dataSpec.withRequestHeaders(api.mediaRequestHeadersFor(dataSpec.uri.toString()))
        }
        val exoPlayer = ExoPlayer.Builder(this)
            .setRenderersFactory(PlaybackRenderersFactory(this))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                volume = PlaybackVolumeStore.read(this@PlaybackService)
                setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                setHandleAudioBecomingNoisy(true)
            }
        player = exoPlayer
        exoPlayer.addListener(object : androidx.media3.common.Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                currentAudioSessionId = audioSessionId
                if (!equalizerController.updateSession(audioSessionId)) {
                    Log.w(TAG, "Could not bind equalizer to audio session $audioSessionId")
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val trackId = exoPlayer.currentMediaItem?.mediaId.orEmpty()
                Log.e("PersonalMusicPlayback", "Playback failed for track $trackId (${error.errorCodeName})", error)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                Log.i(TAG, "media transition reason=$reason index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount} playing=${exoPlayer.isPlaying} local=${mediaItem?.localConfiguration?.uri?.scheme == "file"}")
                captureListeningSegment()
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && listeningMs < meaningfulListeningThreshold()) {
                    listeningEventType = "skipped"
                }
                flushOfflineListeningEvent()
                beginListeningTrack(mediaItem)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                Log.i(TAG, "playback state=${playbackStateName(playbackState)} index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount} playWhenReady=${exoPlayer.playWhenReady} playing=${exoPlayer.isPlaying}")
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                Log.i(TAG, "playWhenReady=$playWhenReady reason=$reason state=${playbackStateName(exoPlayer.playbackState)} index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount}")
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (listeningTrackId.isBlank()) beginListeningTrack(player?.currentMediaItem)
                    if (segmentStartedAt == 0L) segmentStartedAt = SystemClock.elapsedRealtime()
                } else {
                    captureListeningSegment()
                    saveOfflineListeningEvent()
                }
            }
        })
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): ConnectionResult {
                    val result = super.onConnect(mediaSession, controller)
                    Log.i(
                        TAG,
                        "controller connected package=${controller.packageName} uid=${controller.uid} " +
                            "playPause=${exoPlayer.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)} " +
                            "previous=${exoPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)} " +
                            "next=${exoPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)}",
                    )
                    return result
                }

                @Deprecated("Diagnostic trace for incoming media-session commands")
                override fun onPlayerCommandRequest(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    playerCommand: Int
                ): Int {
                    Log.i(TAG, "session command=$playerCommand controller=${controller.packageName} index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount} hasNext=${exoPlayer.hasNextMediaItem()} state=${playbackStateName(exoPlayer.playbackState)} playing=${exoPlayer.isPlaying}")
                    return SessionResult.RESULT_SUCCESS
                }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        Log.i(TAG, "service destroying index=${player?.currentMediaItemIndex} count=${player?.mediaItemCount} state=${player?.let { playbackStateName(it.playbackState) }} playing=${player?.isPlaying}")
        captureListeningSegment()
        flushOfflineListeningEvent()
        if (::equalizerController.isInitialized) equalizerController.release()
        audioPreferences.unregisterOnSharedPreferenceChangeListener(audioPreferencesListener)
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        Log.i(TAG, "task removed index=${player?.currentMediaItemIndex} count=${player?.mediaItemCount} state=${player?.let { playbackStateName(it.playbackState) }} playing=${player?.isPlaying}")
        super.onTaskRemoved(rootIntent)
    }

    private fun beginListeningTrack(mediaItem: MediaItem?) {
        listeningTrackId = mediaItem?.mediaId.orEmpty()
        listeningMs = 0L
        listeningDurationMs = mediaItem?.mediaMetadata?.extras?.getLong("duration_seconds")?.times(1000L) ?: 0L
        listeningEventType = "played"
        listeningEventId = UUID.randomUUID().toString().replace("-", "")
        listeningOccurredAt = Instant.now().toString()
        segmentStartedAt = if (player?.isPlaying == true) SystemClock.elapsedRealtime() else 0L
    }

    private fun meaningfulListeningThreshold(): Long = if (listeningDurationMs > 0) {
        minOf(30_000L, maxOf(1_000L, listeningDurationMs / 2L))
    } else 30_000L

    private fun captureListeningSegment() {
        if (segmentStartedAt != 0L) {
            listeningMs += (SystemClock.elapsedRealtime() - segmentStartedAt).coerceAtLeast(0L)
            segmentStartedAt = 0L
        }
    }

    private fun flushOfflineListeningEvent() = saveOfflineListeningEvent()

    private fun saveOfflineListeningEvent() {
        if (listeningTrackId.isNotBlank() && listeningEventId.isNotBlank()) {
            offlineStore.queueListeningEvent(
                api.savedAccountId(), listeningTrackId, listeningEventId, listeningMs, listeningOccurredAt, listeningEventType
            )
        }
    }

    companion object {
        private const val TAG = "PersonalMusicPlayback"

        private fun playbackStateName(state: Int): String = when (state) {
            Player.STATE_IDLE -> "idle"
            Player.STATE_BUFFERING -> "buffering"
            Player.STATE_READY -> "ready"
            Player.STATE_ENDED -> "ended"
            else -> "unknown($state)"
        }

        fun mediaItems(api: ServerApi, offlineStore: OfflineStore, accountId: String, tracks: List<Track>): List<MediaItem> = tracks.map { track ->
            val extras = Bundle().apply { putLong("duration_seconds", track.durationSeconds) }
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setExtras(extras)
                .setArtworkUri(
                    offlineStore.localArtwork(accountId, track.id)?.let { android.net.Uri.fromFile(it) }
                        ?: api.artworkUrl(track.artworkUrl).takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                )
                .build()
            val localFile = offlineStore.localFile(accountId, track.id, track.contentSha256, track.byteSize)
            val audioUri = localFile?.let { android.net.Uri.fromFile(it) } ?: android.net.Uri.parse(api.audioUrl(track.id))
            MediaItem.Builder().setMediaId(track.id).setUri(audioUri).setMediaMetadata(metadata).build()
        }
    }
}

private class AndroidSessionEqualizer(private val equalizer: Equalizer) : SessionEqualizerEffect {
    override val centerFrequenciesHz: List<Int> = (0 until equalizer.numberOfBands.toInt())
        .map { band -> equalizer.getCenterFreq(band.toShort()) / 1_000 }
    private val levelRange = equalizer.bandLevelRange
    override val minimumMillibels: Int = levelRange[0].toInt()
    override val maximumMillibels: Int = levelRange[1].toInt()

    override var enabled: Boolean
        get() = equalizer.enabled
        set(value) { equalizer.enabled = value }

    override fun setBandLevel(index: Int, levelMillibels: Int) {
        equalizer.setBandLevel(index.toShort(), levelMillibels.toShort())
    }

    override fun release() = equalizer.release()
}
