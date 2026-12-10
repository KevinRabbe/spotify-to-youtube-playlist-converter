package com.kevin.personalmusic

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.text.Editable
import android.text.TextWatcher
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor

@UnstableApi
class MainActivity : ComponentActivity() {
    private lateinit var api: ServerApi
    private lateinit var offlineStore: OfflineStore
    private lateinit var serverInput: EditText
    private lateinit var usernameInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var status: TextView
    private lateinit var songs: LinearLayout
    private lateinit var nowPlaying: TextView
    private lateinit var searchInput: EditText
    private lateinit var filters: LinearLayout
    private lateinit var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>
    private var controller: MediaController? = null
    private var tracks: List<Track> = emptyList()
    private var playlists: List<MusicPlaylist> = emptyList()
    private var visibleTracks: List<Track> = emptyList()
    private var favoritesOnly = false
    private var accountId = ""
    private var offlineMode = false
    private var latestSyncReport = PlaylistSyncReport(0, emptyList())
    private var latestListeningSyncIssue: String? = null
    private var latestBackgroundSyncIssue: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = ServerApi(applicationContext)
        offlineStore = OfflineStore(applicationContext)
        PlaylistSyncScheduler.refresh(applicationContext)
        buildScreen()
        connectController()
        requestNotificationPermission()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp, 24.dp, 20.dp, 12.dp)
            setBackgroundColor(0xFF101722.toInt())
        }
        val title = TextView(this).apply { text = "Personal Music"; textSize = 25f; setTextColor(0xFFF3F6FB.toInt()) }
        root.addView(title)
        status = TextView(this).apply { text = "Connect to your music server"; setTextColor(0xFFB8C3D0.toInt()); setPadding(0, 8.dp, 0, 8.dp) }
        root.addView(status)
        serverInput = EditText(this).apply {
            hint = "https://server.tailnet.ts.net"
            setSingleLine()
            setText(api.serverUrl())
            setTextColor(0xFFF3F6FB.toInt())
            setHintTextColor(0xFF8794A5.toInt())
        }
        root.addView(serverInput, matchWrap())
        usernameInput = EditText(this).apply { hint = "Username"; setSingleLine(); setTextColor(0xFFF3F6FB.toInt()); setHintTextColor(0xFF8794A5.toInt()) }
        root.addView(usernameInput, matchWrap())
        passwordInput = EditText(this).apply { hint = "Password"; setSingleLine(); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(0xFFF3F6FB.toInt()); setHintTextColor(0xFF8794A5.toInt()) }
        root.addView(passwordInput, matchWrap())
        val signIn = Button(this).apply { text = "Connect and sign in"; setOnClickListener { signIn() } }
        root.addView(signIn, matchWrap())
        root.addView(Button(this).apply {
            text = "Sign out and revoke this device"
            setOnClickListener { signOut() }
        }, matchWrap())
        root.addView(Button(this).apply {
            text = "Reconnect using saved session"
            setOnClickListener { reconnect() }
        }, matchWrap())
        root.addView(Button(this).apply {
            text = "Open downloaded music offline"
            setOnClickListener { openOfflineLibrary() }
        }, matchWrap())

        searchInput = EditText(this).apply {
            hint = "Search songs, artists, albums"
            setSingleLine()
            setTextColor(0xFFF3F6FB.toInt())
            setHintTextColor(0xFF8794A5.toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = showTracks()
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        root.addView(searchInput, matchWrap())
        filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(filters, matchWrap())

        nowPlaying = TextView(this).apply { text = "Nothing playing"; textSize = 18f; setTextColor(0xFFF3F6FB.toInt()); setPadding(0, 18.dp, 0, 8.dp) }
        root.addView(nowPlaying)
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(this).apply {
            text = "Smart shuffle"
            contentDescription = "Shuffle tracks while avoiding consecutive tracks by the same artist when possible"
            setOnClickListener {
                if (visibleTracks.isEmpty()) {
                    status.text = "No tracks are available to shuffle."
                    return@setOnClickListener
                }
                val shuffled = IntelligentShuffle.order(
                    visibleTracks,
                    avoidSameArtist = offlineStore.avoidSameArtistOnShuffle(),
                    favorFavorites = offlineStore.favorFavoritesOnShuffle(),
                    discoverLessPlayed = offlineStore.discoverLessPlayedOnShuffle(),
                    downRankSkipped = offlineStore.downRankSkippedOnShuffle(),
                )
                val queue = PlaybackService.mediaItems(api, offlineStore, accountId, shuffled)
                controller?.let { player ->
                    player.setMediaItems(queue, 0, 0L)
                    player.prepare()
                    player.play()
                } ?: run { status.text = "The playback service is still connecting. Try again." }
            }
        })
        controls.addView(Button(this).apply { text = "Previous"; setOnClickListener { controller?.seekToPreviousMediaItem() } })
        controls.addView(Button(this).apply { text = "Play / pause"; setOnClickListener { controller?.let { if (it.isPlaying) it.pause() else it.play() } } })
        controls.addView(Button(this).apply { text = "Next"; setOnClickListener { controller?.seekToNextMediaItem() } })
        root.addView(controls, matchWrap())
        val shuffleSettings = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val artistFavoriteSettings = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        artistFavoriteSettings.addView(CheckBox(this).apply {
            text = "Avoid same artist"; setTextColor(0xFFB8C3D0.toInt()); isChecked = offlineStore.avoidSameArtistOnShuffle()
            setOnCheckedChangeListener { _, checked -> offlineStore.setAvoidSameArtistOnShuffle(checked) }
        })
        artistFavoriteSettings.addView(CheckBox(this).apply {
            text = "Favor favorites"; setTextColor(0xFFB8C3D0.toInt()); isChecked = offlineStore.favorFavoritesOnShuffle()
            setOnCheckedChangeListener { _, checked -> offlineStore.setFavorFavoritesOnShuffle(checked) }
        })
        val discoverySettings = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        discoverySettings.addView(CheckBox(this).apply {
            text = "Discover less played"; setTextColor(0xFFB8C3D0.toInt()); isChecked = offlineStore.discoverLessPlayedOnShuffle()
            setOnCheckedChangeListener { _, checked -> offlineStore.setDiscoverLessPlayedOnShuffle(checked) }
        })
        discoverySettings.addView(CheckBox(this).apply {
            text = "Down-rank skips"; setTextColor(0xFFB8C3D0.toInt()); isChecked = offlineStore.downRankSkippedOnShuffle()
            setOnCheckedChangeListener { _, checked -> offlineStore.setDownRankSkippedOnShuffle(checked) }
        })
        shuffleSettings.addView(artistFavoriteSettings)
        shuffleSettings.addView(discoverySettings)
        root.addView(shuffleSettings, matchWrap())

        songs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(songs) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun signIn() {
        val enteredServer = serverInput.text.toString()
        val username = usernameInput.text.toString().trim()
        val password = passwordInput.text.toString()
        status.text = "Connecting…"
        lifecycleScope.launch {
            try {
                val library = withContext(Dispatchers.IO) {
                    api.setServerUrl(enteredServer)
                    val userId = api.login(username, password)
                    api.registerDevice(userId)
                    refreshLibraryAndSync()
                }
                passwordInput.setText("")
                showLibrary(library, false)
                status.text = syncStatus("Signed in · ${tracks.size} tracks", latestSyncReport)
                connectController()
            } catch (error: Exception) {
                status.text = error.message ?: "Could not connect to the server."
            }
        }
    }

    private fun signOut() {
        status.text = "Signing out…"
        lifecycleScope.launch {
            try { withContext(Dispatchers.IO) { api.logout() } }
            catch (_: Exception) {}
            PlaylistSyncScheduler.refresh(applicationContext)
            controller?.stop()
            controller?.clearMediaItems()
            controller?.release()
            controller = null
            tracks = emptyList()
            accountId = ""
            playlists = emptyList()
            offlineMode = false
            songs.removeAllViews()
            filters.removeAllViews()
            status.text = "Signed out. The Android device session was revoked."
        }
    }

    private fun reconnect() {
        status.text = "Reconnecting…"
        lifecycleScope.launch {
            try {
                val library = withContext(Dispatchers.IO) {
                    refreshLibraryAndSync()
                }
                showLibrary(library, false)
                status.text = syncStatus("Reconnected · ${tracks.size} tracks", latestSyncReport)
                connectController()
            } catch (error: Exception) {
                status.text = error.message ?: "Reconnect failed. Sign in again when the server is reachable."
            }
        }
    }

    private fun showTracks() {
        songs.removeAllViews()
        val query = searchInput.text.toString().trim().lowercase()
        visibleTracks = tracks.filter { track ->
            (!favoritesOnly || track.favorite) && (query.isBlank() || listOf(track.title, track.artist, track.album).any { it.lowercase().contains(query) })
        }
        visibleTracks.forEach { track ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val play = Button(this).apply {
                text = if (track.artist.isBlank()) track.title else "${track.title}\n${track.artist}"
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener {
                    controller?.let { player ->
                        val queue = PlaybackService.mediaItems(api, offlineStore, accountId, visibleTracks)
                        val start = visibleTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                        player.setMediaItems(queue, start, 0L)
                        player.prepare()
                        player.play()
                    } ?: run { status.text = "The playback service is still connecting. Try again." }
                }
            }
            row.addView(play, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val download = Button(this).apply {
                val downloaded = offlineStore.localFile(accountId, track.id, track.contentSha256, track.byteSize) != null
                text = if (offlineStore.isManuallyDownloaded(accountId, track.id)) "Remove download" else if (downloaded) "Pin offline" else "Download"
                isEnabled = !offlineMode && track.contentSha256.isNotBlank() && track.byteSize > 0 && accountId.isNotBlank()
                setOnClickListener {
                    if (offlineStore.isManuallyDownloaded(accountId, track.id)) {
                        offlineStore.removeManualDownload(accountId, track.id)
                        text = if (offlineStore.localFile(accountId, track.id, track.contentSha256, track.byteSize) != null) "Pin offline" else "Download"
                        status.text = if (text == "Pin offline") "Removed the personal download; a selected playlist still keeps this track offline." else "Removed ${track.title} from this device."
                    } else {
                        if (offlineStore.wifiOnly() && !offlineStore.isOnWifi()) {
                            status.text = "Downloads are set to Wi-Fi only. Change the Wi-Fi-only option or connect to Wi-Fi."
                            return@setOnClickListener
                        }
                        isEnabled = false
                        text = "Downloading…"
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    offlineStore.download(api, accountId, track) { done, total ->
                                        runOnUiThread { status.text = if (total > 0) "Downloading ${track.title} · ${done * 100 / total}%" else "Downloading ${track.title}…" }
                                    }
                                    runCatching { offlineStore.cacheArtwork(api, accountId, track) }
                                }
                                text = "Remove download"
                                status.text = "Saved ${track.title} for offline playback."
                            } catch (error: Exception) {
                                text = "Download"
                                status.text = error.message ?: "Offline download failed."
                            } finally { isEnabled = true }
                        }
                    }
                }
            }
            row.addView(download, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            songs.addView(row, matchWrap())
        }
    }

    private fun showFilters() {
        filters.removeAllViews()
        filters.addView(Button(this).apply { text = "All songs"; setOnClickListener { favoritesOnly = false; showTracks() } })
        filters.addView(Button(this).apply { text = "Favorites"; setOnClickListener { favoritesOnly = true; showTracks() } })
        filters.addView(Button(this).apply {
            text = if (offlineStore.wifiOnly()) "Wi-Fi only: on" else "Wi-Fi only: off"
            isEnabled = !offlineMode
            setOnClickListener {
                offlineStore.setWifiOnly(!offlineStore.wifiOnly())
                PlaylistSyncScheduler.refresh(applicationContext)
                showFilters()
                status.text = if (offlineStore.wifiOnly()) "Playlist sync and downloads now require Wi-Fi." else "Playlist sync and downloads may use mobile data."
            }
        })
        playlists.forEach { playlist ->
            val group = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            group.addView(Button(this).apply {
                text = playlist.name
                setOnClickListener {
                    val ordered = playlist.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
                    if (ordered.isEmpty()) { status.text = "This playlist is empty."; return@setOnClickListener }
                    controller?.let { player ->
                        val items = PlaybackService.mediaItems(api, offlineStore, accountId, ordered)
                        player.setMediaItems(items, 0, 0L)
                        player.prepare()
                        player.play()
                    }
                }
            })
            if (!offlineMode) {
                group.addView(Button(this).apply {
                    text = if (offlineStore.isPlaylistSyncEnabled(accountId, playlist.id)) "Stop offline sync" else "Keep playlist offline"
                    setOnClickListener {
                        val enable = !offlineStore.isPlaylistSyncEnabled(accountId, playlist.id)
                        offlineStore.setPlaylistSync(accountId, playlist, enable)
                        PlaylistSyncScheduler.refresh(applicationContext)
                        text = if (enable) "Stop offline sync" else "Keep playlist offline"
                        if (!enable) {
                            status.text = "Playlist removed from offline sync. Tracks still needed by other playlists stay on this device."
                        } else {
                            status.text = "Syncing ${playlist.name}…"
                            lifecycleScope.launch {
                                try {
                                    val report = withContext(Dispatchers.IO) {
                                        val result = offlineStore.syncSelectedPlaylists(api, accountId, LibrarySnapshot(accountId, tracks, playlists)) { title, done, total ->
                                            runOnUiThread { status.text = if (total > 0) "Syncing $title · ${done * 100 / total}%" else "Syncing $title…" }
                                        }
                                        playlist.trackIds.distinct().mapNotNull { id -> tracks.firstOrNull { it.id == id } }.forEach { runCatching { offlineStore.cacheArtwork(api, accountId, it) } }
                                        result
                                    }
                                    status.text = syncStatus("${playlist.name} is set to stay offline", report)
                                } catch (error: Exception) { status.text = error.message ?: "Playlist sync failed." }
                            }
                        }
                    }
                })
            }
            filters.addView(group)
        }
    }

    private fun showLibrary(library: LibrarySnapshot, offline: Boolean) {
        tracks = library.tracks
        accountId = library.userId
        playlists = library.playlists
        offlineMode = offline
        favoritesOnly = false
        searchInput.setText("")
        showFilters()
        showTracks()
    }

    private fun openOfflineLibrary() {
        val savedAccount = api.savedAccountId()
        val snapshot = offlineStore.cachedSnapshot(savedAccount, onlyOfflineTracks = true)
        if (snapshot == null || snapshot.tracks.isEmpty()) {
            status.text = "No downloaded tracks are available offline yet. Connect once and download music first."
            return
        }
        showLibrary(snapshot, true)
        status.text = listOfNotNull("Offline library · ${snapshot.tracks.size} downloaded tracks", offlineStore.backgroundSyncFailureMessage(savedAccount)).joinToString(" · ")
        connectController()
    }

    private fun refreshLibraryAndSync(): LibrarySnapshot {
        val snapshot = api.loadLibrary()
        api.registerDevice(snapshot.userId)
        offlineStore.saveSnapshot(snapshot.userId, snapshot)
        latestBackgroundSyncIssue = offlineStore.backgroundSyncFailureMessage(snapshot.userId)
        latestListeningSyncIssue = null
        runCatching { api.syncListeningEvents(offlineStore.pendingEvents(snapshot.userId)) }
            .onSuccess { listeningReport ->
                offlineStore.removeAcceptedEvents(listeningReport.accepted)
                if (listeningReport.rejected.isNotEmpty()) {
                    latestListeningSyncIssue = "${listeningReport.rejected.size} listening event(s) were not accepted and remain saved on this device."
                }
            }
            .onFailure {
                if (offlineStore.pendingEvents(snapshot.userId).isNotEmpty()) {
                    latestListeningSyncIssue = "Listening history could not sync; pending events remain saved on this device."
                }
        }
        latestSyncReport = offlineStore.syncSelectedPlaylists(api, snapshot.userId, snapshot) { title, done, total ->
            runOnUiThread { status.text = if (total > 0) "Syncing $title · ${done * 100 / total}%" else "Syncing $title…" }
        }
        if (latestSyncReport.failures.isNotEmpty() || latestListeningSyncIssue != null) offlineStore.setBackgroundSyncFailed(snapshot.userId, true)
        else if (!latestSyncReport.deferredByWifiOnly) offlineStore.setBackgroundSyncFailed(snapshot.userId, false)
        snapshot.tracks.filter { offlineStore.localFile(snapshot.userId, it.id, it.contentSha256, it.byteSize) != null }
            .forEach { runCatching { offlineStore.cacheArtwork(api, snapshot.userId, it) } }
        PlaylistSyncScheduler.refresh(applicationContext)
        return snapshot
    }

    private fun syncStatus(prefix: String, report: PlaylistSyncReport): String = listOfNotNull(
        prefix,
        when {
            report.failures.isNotEmpty() -> "${report.failures.size} playlist sync failure(s): ${report.failures.first()}"
            report.deferredByWifiOnly -> "playlist sync will start when Wi-Fi is available"
            else -> null
        },
        if (report.failures.isEmpty()) latestBackgroundSyncIssue ?: offlineStore.backgroundSyncFailureMessage(accountId) else null,
        latestListeningSyncIssue
    ).joinToString(" · ")

    private fun connectController() {
        controller?.release()
        controller = null
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture.addListener({
            try {
                controller = controllerFuture.get().also { player ->
                    player.addListener(object : Player.Listener {
                        override fun onMediaMetadataChanged(metadata: androidx.media3.common.MediaMetadata) {
                            nowPlaying.text = listOfNotNull(metadata.title?.toString(), metadata.artist?.toString()?.takeIf { it.isNotBlank() }).joinToString(" · ")
                        }

                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            status.text = "Playback failed (${error.errorCodeName}). Check the connection and try the song again."
                        }
                    })
                }
            } catch (_: Exception) { status.text = "Could not start the audio service." }
        }, Executor { command -> runOnUiThread(command) })
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
        }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private val Int.dp: Int get() = (this * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }
}
