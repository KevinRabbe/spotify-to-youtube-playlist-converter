package com.kevin.personalmusic

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
    private data class PlaylistPreviewSnapshot(
        val items: List<MediaItem>,
        val currentIndex: Int,
        val positionMs: Long,
        val repeatMode: Int,
        val shuffleModeEnabled: Boolean,
        val shuffleOrder: androidx.media3.exoplayer.source.ShuffleOrder,
        val wasPlaying: Boolean,
    )

    private var session: MediaSession? = null
    private var player: ExoPlayer? = null
    private var standbyPlayer: ExoPlayer? = null
    private var activePlayerListener: Player.Listener? = null
    private var playerFactory: ((Boolean) -> ExoPlayer)? = null
    private val equalizerProcessors = java.util.IdentityHashMap<ExoPlayer, EqualizerAudioProcessor>()
    private val loudnessNormalizers = java.util.IdentityHashMap<ExoPlayer, LoudnessNormalizationAudioProcessor>()
    private lateinit var offlineStore: OfflineStore
    private lateinit var api: ServerApi
    private var listeningTrackId = ""
    private var listeningMs = 0L
    private var listeningDurationMs = 0L
    private var listeningEventType = "played"
    private var segmentStartedAt = 0L
    private var listeningEventId = ""
    private var listeningOccurredAt = ""
    private val audioPreferences by lazy { getSharedPreferences("playback_audio", MODE_PRIVATE) }
    private val audioPreferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            AudioSettingsStore.SETTINGS_KEY -> equalizerProcessors.values.forEach { it.settings = AudioSettingsStore.read(this) }
            PlaybackVolumeStore.VOLUME_KEY -> {
                masterVolume = PlaybackVolumeStore.read(this)
                applyCrossfadeVolumes()
            }
            CrossfadeSettingsStore.DURATION_KEY -> {
                crossfadeDurationMs = CrossfadeSettingsStore.read(this)
                if (crossfadeDurationMs == 0) cancelCrossfade()
            }
            LoudnessNormalizationSettingsStore.ENABLED_KEY -> {
                val enabled = LoudnessNormalizationSettingsStore.read(this)
                loudnessNormalizers.values.forEach { it.enabled = enabled }
            }
        }
    }
    private val playerHandler = Handler(Looper.getMainLooper())
    private var crossfadeDurationMs = CrossfadePolicy.DEFAULT_DURATION_MS
    private var crossfadeStartPositionMs = 0L
    private var activeCrossfadeDurationMs = 0L
    private var crossfadeTargetMediaId = ""
    private var crossfadeFromMediaId = ""
    private var crossfadeInProgress = false
    private var masterVolume = PlaybackVolumePolicy.DEFAULT
    private var playlistPreviewSnapshot: PlaylistPreviewSnapshot? = null
    private var playlistPreviewTrackId = ""
    private val crossfadeObserver = object : Runnable {
        override fun run() {
            updateCrossfade()
            playerHandler.postDelayed(this, CROSSFADE_TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        currentInstance = this
        Log.i(TAG, "service created")
        api = ServerApiProvider.create(applicationContext)
        offlineStore = OfflineStore(applicationContext)
        crossfadeDurationMs = CrossfadeSettingsStore.read(this)
        masterVolume = PlaybackVolumeStore.read(this)
        audioPreferences.registerOnSharedPreferenceChangeListener(audioPreferencesListener)
        val httpFactory = DefaultHttpDataSource.Factory().setUserAgent("PersonalMusicAndroid/0.1.0")
        val defaultDataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val dataSourceFactory = ResolvingDataSource.Factory(defaultDataSourceFactory) { dataSpec ->
            dataSpec.withRequestHeaders(api.mediaRequestHeadersFor(dataSpec.uri.toString()))
        }
        val audioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        playerFactory = { handleAudioFocus ->
            val equalizer = EqualizerAudioProcessor(AudioSettingsStore.read(this))
            val normalizer = LoudnessNormalizationAudioProcessor(LoudnessNormalizationSettingsStore.read(this))
            val built = ExoPlayer.Builder(this)
                .setRenderersFactory(PlaybackRenderersFactory(this, arrayOf(equalizer, normalizer)))
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
            equalizerProcessors[built] = equalizer
            loudnessNormalizers[built] = normalizer
            built
                .apply {
                    volume = if (handleAudioFocus) masterVolume else 0f
                    setAudioAttributes(audioAttributes, handleAudioFocus)
                    setHandleAudioBecomingNoisy(handleAudioFocus)
                }
        }
        val exoPlayer = checkNotNull(playerFactory).invoke(true)
        val standby = checkNotNull(playerFactory).invoke(false)
        player = exoPlayer
        standbyPlayer = standby
        attachActivePlayerListener(exoPlayer)
        playerHandler.post(crossfadeObserver)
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
                    val active = player
                    Log.i(
                        TAG,
                        "controller connected package=${controller.packageName} uid=${controller.uid} " +
                            "playPause=${active?.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)} " +
                            "previous=${active?.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)} " +
                            "next=${active?.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)}",
                    )
                    return result
                }

                @Deprecated("Diagnostic trace for incoming media-session commands")
                override fun onPlayerCommandRequest(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    playerCommand: Int
                ): Int {
                    val active = player
                    Log.i(TAG, "session command=$playerCommand controller=${controller.packageName} index=${active?.currentMediaItemIndex} count=${active?.mediaItemCount} hasNext=${active?.hasNextMediaItem()} state=${active?.playbackState?.let(::playbackStateName)} playing=${active?.isPlaying}")
                    return SessionResult.RESULT_SUCCESS
                }
            })
            .build()
    }

    private fun attachActivePlayerListener(exoPlayer: ExoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (player !== exoPlayer) return
                val trackId = exoPlayer.currentMediaItem?.mediaId.orEmpty()
                Log.e("PersonalMusicPlayback", "Playback failed for track $trackId (${error.errorCodeName})", error)
                if (isPlaylistPreview(exoPlayer.currentMediaItem)) stopPlaylistPreviewInternal()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (player !== exoPlayer) return
                if (crossfadeInProgress && mediaItem?.mediaId == crossfadeTargetMediaId && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    finishCrossfade()
                    return
                }
                if (crossfadeInProgress) cancelCrossfade()
                loudnessNormalizers[exoPlayer]?.resetTrack()
                Log.i(TAG, "media transition reason=$reason index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount} playing=${exoPlayer.isPlaying} local=${mediaItem?.localConfiguration?.uri?.scheme == "file"}")
                captureListeningSegment()
                if (isPlaylistPreview(mediaItem)) {
                    flushOfflineListeningEvent()
                    clearListeningTrack()
                    return
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && listeningMs < meaningfulListeningThreshold()) {
                    listeningEventType = "skipped"
                }
                flushOfflineListeningEvent()
                beginListeningTrack(mediaItem)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player !== exoPlayer) return
                Log.i(TAG, "playback state=${playbackStateName(playbackState)} index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount} playWhenReady=${exoPlayer.playWhenReady} playing=${exoPlayer.isPlaying}")
                if (playbackState == Player.STATE_ENDED && isPlaylistPreview(exoPlayer.currentMediaItem)) stopPlaylistPreviewInternal()
                else if (playbackState == Player.STATE_ENDED) cancelCrossfade()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (player === exoPlayer && crossfadeInProgress) cancelCrossfade()
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (player === exoPlayer && crossfadeInProgress && reason == Player.DISCONTINUITY_REASON_SEEK) cancelCrossfade()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (player !== exoPlayer) return
                Log.i(TAG, "playWhenReady=$playWhenReady reason=$reason state=${playbackStateName(exoPlayer.playbackState)} index=${exoPlayer.currentMediaItemIndex} count=${exoPlayer.mediaItemCount}")
                if (!playWhenReady) cancelCrossfade()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player !== exoPlayer) return
                if (isPlaylistPreview(exoPlayer.currentMediaItem)) return
                if (isPlaying) {
                    if (listeningTrackId.isBlank()) beginListeningTrack(player?.currentMediaItem)
                    if (segmentStartedAt == 0L) segmentStartedAt = SystemClock.elapsedRealtime()
                } else {
                    captureListeningSegment()
                    saveOfflineListeningEvent()
                }
            }
        }
        activePlayerListener = listener
        exoPlayer.addListener(listener)
    }

    private fun startPlaylistPreviewInternal(item: MediaItem): Boolean {
        val active = player ?: return false
        if (playlistPreviewSnapshot == null) {
            playlistPreviewSnapshot = PlaylistPreviewSnapshot(
                items = (0 until active.mediaItemCount).map(active::getMediaItemAt),
                currentIndex = active.currentMediaItemIndex.coerceAtLeast(0),
                positionMs = active.currentPosition.coerceAtLeast(0L),
                repeatMode = active.repeatMode,
                shuffleModeEnabled = active.shuffleModeEnabled,
                shuffleOrder = active.shuffleOrder,
                wasPlaying = active.isPlaying,
            )
        }
        cancelCrossfade()
        active.pause()
        val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle()).apply {
            putBoolean(PLAYLIST_PREVIEW_EXTRA, true)
        }
        val preview = item.buildUpon()
            .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build())
            .build()
        playlistPreviewTrackId = item.mediaId
        active.repeatMode = Player.REPEAT_MODE_OFF
        active.shuffleModeEnabled = false
        active.setMediaItems(listOf(preview), 0, 0L)
        active.prepare()
        active.play()
        return true
    }

    private fun stopPlaylistPreviewInternal(): Boolean {
        val snapshot = playlistPreviewSnapshot ?: return false
        playlistPreviewSnapshot = null
        playlistPreviewTrackId = ""
        val active = player ?: return false
        cancelCrossfade()
        active.pause()
        active.repeatMode = snapshot.repeatMode
        active.shuffleModeEnabled = false
        if (snapshot.items.isEmpty()) {
            active.clearMediaItems()
        } else {
            active.setMediaItems(snapshot.items, snapshot.currentIndex.coerceIn(snapshot.items.indices), snapshot.positionMs)
            active.setShuffleOrder(snapshot.shuffleOrder)
            active.repeatMode = snapshot.repeatMode
            active.shuffleModeEnabled = snapshot.shuffleModeEnabled
            active.prepare()
            if (snapshot.wasPlaying) active.play() else active.pause()
        }
        if (!snapshot.wasPlaying) clearListeningTrack()
        return true
    }

    private fun clearListeningTrack() {
        listeningTrackId = ""
        listeningMs = 0L
        listeningDurationMs = 0L
        listeningEventType = "played"
        segmentStartedAt = 0L
        listeningEventId = ""
        listeningOccurredAt = ""
    }

    private fun updateCrossfade() {
        val active = player ?: return
        if (crossfadeInProgress) {
            val standby = standbyPlayer ?: return cancelCrossfade()
            when (CrossfadePolicy.tickAction(active.playWhenReady, active.isPlaying)) {
                CrossfadeTickAction.CANCEL -> {
                    cancelCrossfade()
                    return
                }
                CrossfadeTickAction.HOLD_FOR_BUFFERING -> {
                    standby.pause()
                    return
                }
                CrossfadeTickAction.ADVANCE -> Unit
            }
            if (standby.currentMediaItem?.mediaId != crossfadeTargetMediaId) {
                cancelCrossfade()
                return
            }
            // A brief renderer/source rebuffer pauses both sides; a user pause cancels above.
            val elapsed = (active.currentPosition - crossfadeStartPositionMs).coerceAtLeast(0L)
            val progress = (elapsed.toFloat() / activeCrossfadeDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            applyCrossfadeVolumes(progress)
            if (standby.playbackState == Player.STATE_READY && !standby.isPlaying) standby.play()
            if (progress >= 1f) finishCrossfade()
            return
        }

        if (!active.isPlaying || crossfadeDurationMs <= 0) return
        val duration = active.duration
        if (duration <= 0L || duration == C.TIME_UNSET) return
        val nextIndex = active.nextMediaItemIndex
        if (nextIndex !in 0 until active.mediaItemCount) return
        val nextItem = active.getMediaItemAt(nextIndex)
        if (nextItem.mediaId.isBlank() || nextItem.mediaId == active.currentMediaItem?.mediaId) return
        val remaining = duration - active.currentPosition
        if (remaining > crossfadeDurationMs + CROSSFADE_PRELOAD_MS) return

        val standby = standbyPlayer ?: return
        if (!standbyMatches(active, standby, nextIndex)) prepareStandby(active, standby, nextIndex)
        if (remaining <= crossfadeDurationMs && standby.playbackState == Player.STATE_READY && standby.currentMediaItem?.mediaId == nextItem.mediaId) {
            crossfadeTargetMediaId = nextItem.mediaId
            crossfadeFromMediaId = active.currentMediaItem?.mediaId.orEmpty()
            crossfadeStartPositionMs = active.currentPosition
            activeCrossfadeDurationMs = minOf(crossfadeDurationMs.toLong(), remaining).coerceAtLeast(1L)
            crossfadeInProgress = true
            standby.volume = 0f
            standby.play()
            Log.i(TAG, "crossfade started from=${active.currentMediaItem?.mediaId} to=${nextItem.mediaId} durationMs=$activeCrossfadeDurationMs")
        }
    }

    private fun standbyMatches(active: ExoPlayer, standby: ExoPlayer, nextIndex: Int): Boolean {
        if (standby.playbackState == Player.STATE_IDLE || standby.mediaItemCount != active.mediaItemCount ||
            standby.currentMediaItemIndex != nextIndex || standby.repeatMode != active.repeatMode ||
            standby.shuffleModeEnabled != active.shuffleModeEnabled ||
            !sameShuffleOrder(active, standby)
        ) return false
        return (0 until active.mediaItemCount).all { index -> active.getMediaItemAt(index).mediaId == standby.getMediaItemAt(index).mediaId }
    }

    private fun sameShuffleOrder(first: ExoPlayer, second: ExoPlayer): Boolean {
        if (first.shuffleOrder.length != second.shuffleOrder.length) return false
        var firstIndex = first.shuffleOrder.firstIndex
        var secondIndex = second.shuffleOrder.firstIndex
        repeat(first.shuffleOrder.length) {
            if (firstIndex != secondIndex) return false
            firstIndex = first.shuffleOrder.getNextIndex(firstIndex)
            secondIndex = second.shuffleOrder.getNextIndex(secondIndex)
        }
        return true
    }

    private fun prepareStandby(active: ExoPlayer, standby: ExoPlayer, nextIndex: Int) {
        standby.pause()
        standby.stop()
        standby.clearMediaItems()
        loudnessNormalizers[standby]?.resetTrack()
        standby.volume = 0f
        val items = (0 until active.mediaItemCount).map(active::getMediaItemAt)
        standby.setMediaItems(items, nextIndex, C.TIME_UNSET)
        standby.repeatMode = active.repeatMode
        standby.setShuffleOrder(active.shuffleOrder)
        standby.shuffleModeEnabled = active.shuffleModeEnabled
        standby.prepare()
    }

    private fun applyCrossfadeVolumes(progress: Float? = null) {
        val active = player ?: return
        val standby = standbyPlayer ?: return
        if (!crossfadeInProgress) {
            active.volume = masterVolume
            standby.volume = 0f
            return
        }
        val actualProgress = progress ?: ((active.currentPosition - crossfadeStartPositionMs).toFloat() /
            activeCrossfadeDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        val gains = CrossfadePolicy.gains(actualProgress)
        active.volume = masterVolume * gains.outgoing
        standby.volume = masterVolume * gains.incoming
    }

    private fun cancelCrossfade() {
        val standby = standbyPlayer
        if (standby != null) {
            standby.pause()
            standby.volume = 0f
            if (standby.mediaItemCount > 0) {
                standby.stop()
                standby.clearMediaItems()
            }
        }
        crossfadeInProgress = false
        crossfadeTargetMediaId = ""
        crossfadeFromMediaId = ""
        crossfadeStartPositionMs = 0L
        activeCrossfadeDurationMs = 0L
        player?.volume = masterVolume
    }

    private fun finishCrossfade() {
        val outgoing = player ?: return cancelCrossfade()
        val incoming = standbyPlayer ?: return cancelCrossfade()
        val incomingItem = incoming.currentMediaItem
        if (incomingItem?.mediaId != crossfadeTargetMediaId || incoming.playbackState != Player.STATE_READY || !incoming.isPlaying) {
            cancelCrossfade()
            return
        }
        val outgoingId = outgoing.currentMediaItem?.mediaId
        if (outgoingId != crossfadeFromMediaId && outgoingId != crossfadeTargetMediaId) {
            cancelCrossfade()
            return
        }

        captureListeningSegment()
        flushOfflineListeningEvent()
        activePlayerListener?.let(outgoing::removeListener)
        activePlayerListener = null
        val audioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        incoming.setAudioAttributes(audioAttributes, true)
        incoming.setHandleAudioBecomingNoisy(true)
        incoming.volume = masterVolume
        session?.setPlayer(incoming)
        player = incoming
        standbyPlayer = outgoing
        outgoing.setAudioAttributes(audioAttributes, false)
        outgoing.setHandleAudioBecomingNoisy(false)
        outgoing.volume = 0f
        outgoing.pause()
        outgoing.stop()
        outgoing.clearMediaItems()
        crossfadeInProgress = false
        crossfadeTargetMediaId = ""
        crossfadeFromMediaId = ""
        crossfadeStartPositionMs = 0L
        activeCrossfadeDurationMs = 0L
        attachActivePlayerListener(incoming)
        beginListeningTrack(incomingItem)
        if (incoming.isPlaying) segmentStartedAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "crossfade completed at mediaId=${incomingItem.mediaId} positionMs=${incoming.currentPosition}")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        Log.i(TAG, "service destroying index=${player?.currentMediaItemIndex} count=${player?.mediaItemCount} state=${player?.let { playbackStateName(it.playbackState) }} playing=${player?.isPlaying}")
        playerHandler.removeCallbacks(crossfadeObserver)
        cancelCrossfade()
        captureListeningSegment()
        flushOfflineListeningEvent()
        audioPreferences.unregisterOnSharedPreferenceChangeListener(audioPreferencesListener)
        session?.release()
        session = null
        player?.release()
        player = null
        standbyPlayer?.release()
        standbyPlayer = null
        if (currentInstance === this) currentInstance = null
        equalizerProcessors.clear()
        loudnessNormalizers.clear()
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
        const val PLAYLIST_PREVIEW_EXTRA = "personal_music_playlist_preview"
        @Volatile private var currentInstance: PlaybackService? = null

        fun startPlaylistPreview(item: MediaItem): Boolean = currentInstance?.startPlaylistPreviewInternal(item) == true
        fun stopPlaylistPreview(): Boolean = currentInstance?.stopPlaylistPreviewInternal() == true
        fun isPlaylistPreview(item: MediaItem?): Boolean = item?.mediaMetadata?.extras?.getBoolean(PLAYLIST_PREVIEW_EXTRA) == true
        fun isPlaylistPreviewActive(): Boolean = currentInstance?.playlistPreviewSnapshot != null
        fun isPlaylistPreviewTrack(trackId: String): Boolean =
            trackId.isNotBlank() && currentInstance?.playlistPreviewTrackId == trackId && isPlaylistPreviewActive()
        private const val CROSSFADE_PRELOAD_MS = 2_500
        private const val CROSSFADE_TICK_MS = 50L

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
