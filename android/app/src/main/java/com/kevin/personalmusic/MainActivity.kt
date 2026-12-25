package com.kevin.personalmusic

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import android.widget.ScrollView
import android.widget.TextView
import android.text.Editable
import android.text.TextWatcher
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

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
    private lateinit var librarySummary: TextView
    private lateinit var libraryActions: LinearLayout
    private var libraryDownloadAction: TextView? = null
    private lateinit var appRoot: LinearLayout
    private lateinit var appPage: LinearLayout
    private lateinit var appStatus: TextView
    private lateinit var appPageTitle: TextView
    private lateinit var navButtons: Map<String, TextView>
    private lateinit var dockView: View
    private lateinit var dockProgress: ProgressBar
    private lateinit var dockArt: LinearLayout
    private var dockArtTrackId: String? = null
    private val artwork = ArtworkLoader(lifecycleScope) { findArtwork(it) }
    private lateinit var dockFavorite: TextView
    private lateinit var dockPlay: TextView
    private lateinit var dockNext: TextView
    private lateinit var dockTrack: TextView
    private lateinit var dockArtist: TextView
    private lateinit var nowPlayingTitle: TextView
    private lateinit var nowPlayingArtist: TextView
    private lateinit var nowPlayingState: TextView
    private lateinit var nowPlayingSeek: SeekBar
    private lateinit var nowPlayingTime: TextView
    private lateinit var nowPlayingRepeat: TextView
    private lateinit var nowPlayingToggle: TextView
    private lateinit var nowPlayingVolume: SeekBar
    private lateinit var nowPlayingVolumeLabel: TextView
    private lateinit var playlistEditorContent: LinearLayout
    private lateinit var playlistEditorSearch: EditText
    private lateinit var playlistEditorAddButton: TextView
    private lateinit var playlistEditorAvailableContent: LinearLayout
    private lateinit var playlistEditorPlaylistContent: LinearLayout
    private var playlistEditorWideLayout = false
    private lateinit var globalSearchInput: EditText
    private lateinit var globalSearchResults: LinearLayout
    private lateinit var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>
    private var controller: MediaController? = null
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private var tracks: List<Track> = emptyList()
    private var playlists: List<MusicPlaylist> = emptyList()
    private var libraryCollections: List<MusicCollection> = emptyList()
    private var visibleTracks: List<Track> = emptyList()
    private var libraryPageLimit = LIBRARY_PAGE_SIZE
    private var libraryRenderedItemCount = 0
    private var favoritesOnly = false
    private var downloadedOnly = false
    private var libraryRuleSet: JSONObject? = null
    private var libraryRuleTrackIds: Set<String>? = null
    private var libraryRuleLoading = false
    private var libraryRuleGeneration = 0
    private var libraryMode = "tracks"
    private var librarySortField = "Title"
    private var librarySortAscending = true
    private var selectedTag: String? = null
    private var selectedCollectionId: String? = null
    private var selectedLibraryGroup: LibraryEntityGroup? = null
    private val selectedTrackIds = linkedSetOf<String>()
    private val selectedDownloadedTrackIds = linkedSetOf<String>()
    private var downloadedSearchQuery = ""
    private var bulkDownloadRemovalRunning = false
    private val libraryRemovalInProgress = mutableSetOf<String>()
    private var bulkDownloadRunning = false
    private var bulkDownloadPreflightRunning = false
    private var bulkDownloadStopRequested = false
    private var selectedPlaylistId: String? = null
    private var playlistEditorId: String? = null
    private var playlistEditorPane = "available"
    private var playlistEditorQuery = ""
    private var playlistEditorBusy = false
    private val selectedEditorTrackIds = linkedSetOf<String>()
    private var accountId = ""
    private var offlineMode = false
    private var offlineAvailabilityReady = false
    private var offlineAvailabilityLoading = false
    private var offlineAvailabilityGeneration = 0
    private var verifiedOfflineTrackIds = mutableSetOf<String>()
    private var latestSyncReport = PlaylistSyncReport(0, emptyList())
    private var latestListeningSyncIssue: String? = null
    private var latestBackgroundSyncIssue: String? = null
    private val pendingPlaylistSyncIds = mutableSetOf<String>()
    private var appShellVisible = false
    private var activeDestination = "home"
    private var renderedDestination: String? = null
    private var audioSettingsReturnDestination = "now_playing"
    private var globalSearchQuery = ""
    private var recentSearchSaveRunnable: Runnable? = null
    private var appStatusMessage = "Connected"
    private var statisticsAccountId = ""
    private var statisticsServerUrl = ""
    private var statistics: JSONObject? = null
    private var statisticsLoadingFor: String? = null
    private var statisticsError: String? = null
    private var statisticsRequestGeneration = 0
    private var statisticsActivity: JSONObject? = null
    private var statisticsActivityAccountId = ""
    private var statisticsActivityServerUrl = ""
    private var statisticsActivityLoadingFor: String? = null
    private var storageUsage: StorageUsageSnapshot? = null
    private var storageUsageAccountId = ""
    private var storageUsageServerUrl = ""
    private var storageUsageError: String? = null
    private var storageUsageLoadingFor: String? = null
    private var storageUsageGeneration = 0
    private var statisticsActivityError: String? = null
    private var statisticsActivityGeneration = 0
    private var statisticsPeriod = "30d"
    private var statisticsMetric = "listened_ms"
    private var homeSections = mutableListOf<String>()
    private var homePreferencesAccountId = ""
    private var homeLoadingFor: String? = null
    private var homeError: String? = null
    private var homeRequestGeneration = 0
    private var homeSaving = false
    private var homeSmartPlaylists = emptyList<SmartPlaylistSummary>()
    private var homeShortcuts = HomeShortcutSelection.defaultIds
    private var pendingHomeShortcuts = HomeShortcutSelection.defaultIds.toMutableList()
    private var homeRules = emptyMap<String, String>()
    private var homeDefaultRules = emptyMap<String, String>()
    private var homeCollectionTitle = ""
    private var homeCollectionTracks = emptyList<Track>()
    private val pendingHomeSections = mutableListOf<String>()
    private val pendingHomeRuleChanges = HomeRuleDraft()
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideStatusLine = Runnable { appStatus.visibility = View.GONE }
    private val playbackTicker = object : Runnable {
        override fun run() {
            if (appShellVisible) {
                updatePlaybackDock()
                uiHandler.postDelayed(this, 500L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        playlistEditorId = savedInstanceState?.getString(STATE_PLAYLIST_EDITOR_ID)
        playlistEditorPane = savedInstanceState?.getString(STATE_PLAYLIST_EDITOR_PANE) ?: "available"
        playlistEditorQuery = savedInstanceState?.getString(STATE_PLAYLIST_EDITOR_QUERY).orEmpty()
        selectedEditorTrackIds.addAll(savedInstanceState?.getStringArrayList(STATE_PLAYLIST_EDITOR_SELECTION).orEmpty())
        downloadedSearchQuery = savedInstanceState?.getString(STATE_DOWNLOAD_SEARCH).orEmpty()
        selectedDownloadedTrackIds.addAll(savedInstanceState?.getStringArrayList(STATE_DOWNLOAD_SELECTION).orEmpty())
        libraryPageLimit = savedInstanceState?.getInt(STATE_LIBRARY_PAGE_LIMIT, LIBRARY_PAGE_SIZE) ?: LIBRARY_PAGE_SIZE
        WindowCompat.setDecorFitsSystemWindows(window, false)
        api = ServerApiProvider.create(applicationContext)
        offlineStore = OfflineStore(applicationContext)
        PlaylistSyncScheduler.refresh(applicationContext)
        buildScreen()
        connectController()
        requestNotificationPermission()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val target = if (appShellVisible) BackNavigationPolicy.previous(activeDestination, audioSettingsReturnDestination) else null
                if (target != null) showDestination(target) else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
        if (savedInstanceState?.getBoolean(STATE_OFFLINE_MODE) == true) {
            openOfflineLibrary(
                restoreDestination = savedInstanceState.getString(STATE_ACTIVE_DESTINATION),
                restorePlaylistId = savedInstanceState.getString(STATE_SELECTED_PLAYLIST_ID),
            )
        } else {
            trySavedSession(savedInstanceState?.getString(STATE_ACTIVE_DESTINATION))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_OFFLINE_MODE, offlineMode)
        outState.putString(STATE_ACTIVE_DESTINATION, activeDestination)
        outState.putString(STATE_SELECTED_PLAYLIST_ID, selectedPlaylistId)
        outState.putString(STATE_PLAYLIST_EDITOR_ID, playlistEditorId)
        outState.putString(STATE_PLAYLIST_EDITOR_PANE, playlistEditorPane)
        outState.putString(STATE_PLAYLIST_EDITOR_QUERY, playlistEditorQuery)
        outState.putStringArrayList(STATE_PLAYLIST_EDITOR_SELECTION, ArrayList(selectedEditorTrackIds))
        outState.putString(STATE_DOWNLOAD_SEARCH, downloadedSearchQuery)
        outState.putStringArrayList(STATE_DOWNLOAD_SELECTION, ArrayList(selectedDownloadedTrackIds))
        outState.putInt(STATE_LIBRARY_PAGE_LIMIT, libraryPageLimit)
        super.onSaveInstanceState(outState)
    }

    private fun buildScreen() {
        searchInput = EditText(this).apply {
            hint = "Search songs, artists, albums"
            setSingleLine()
            textSize = 15f
            minHeight = 48.dp
            setPadding(14.dp, 8.dp, 14.dp, 8.dp)
            background = AndroidUi.rounded(AndroidUi.CONTROL, 8.dp.toFloat())
            setTextColor(AndroidUi.PRIMARY_TEXT)
            setHintTextColor(AndroidUi.SECONDARY_TEXT)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = if (appShellVisible && activeDestination == "library") showTracks() else Unit
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        songs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        showLoginScreen()
    }

    private fun showLoginScreen(message: String = "") {
        appShellVisible = false
        uiHandler.removeCallbacks(playbackTicker)
        window.statusBarColor = AndroidUi.CANVAS
        window.navigationBarColor = AndroidUi.CANVAS
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AndroidUi.CANVAS)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp, 30.dp, 24.dp, 24.dp)
        }
        content.addView(AndroidUi.label(this, "Personal Music", 30f, bold = true))
        content.addView(AndroidUi.label(this, "Your library, wherever you listen.", 15f, AndroidUi.SECONDARY_TEXT).apply {
            setPadding(0, 4.dp, 0, 22.dp)
        })
        val card = AndroidUi.card(this)
        card.addView(AndroidUi.label(this, "Connect to your music server", 19f, bold = true))
        card.addView(AndroidUi.label(this, "Use the private HTTPS address provided by your VPN.", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 5.dp, 0, 14.dp) })
        status = AndroidUi.label(this, message.ifBlank { "Sign in to continue." }, 14f, AndroidUi.ACCENT).apply {
            minHeight = 38.dp
            setPadding(0, 0, 0, 8.dp)
        }
        card.addView(status)
        serverInput = loginField("https://server.tailnet.ts.net").apply { setText(api.serverUrl()) }
        card.addView(serverInput, matchWrap())
        usernameInput = loginField("Username")
        card.addView(usernameInput, matchWrap())
        passwordInput = loginField("Password").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setAutofillHints("password")
        }
        card.addView(passwordInput, matchWrap())
        card.addView(AndroidUi.action(this, "Connect and sign in", primary = true) { signIn() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 12.dp }
        })
        if (api.savedAccountId().isNotBlank()) {
            card.addView(AndroidUi.action(this, "Reconnect with saved session") { reconnect() }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp }
            })
        }
        card.addView(AndroidUi.action(this, "Open downloaded music offline") { openOfflineLibrary() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp }
        })
        content.addView(card)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        applySystemBarInsets(root)
    }

    private fun applySystemBarInsets(root: View) {
        val left = root.paddingLeft
        val top = root.paddingTop
        val right = root.paddingRight
        val bottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
            windowInsets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun loginField(hintText: String) = EditText(this).apply {
        hint = hintText
        setSingleLine()
        textSize = 16f
        setTextColor(AndroidUi.PRIMARY_TEXT)
        setHintTextColor(AndroidUi.SECONDARY_TEXT)
        setPadding(12.dp, 10.dp, 12.dp, 10.dp)
        background = AndroidUi.rounded(AndroidUi.CONTROL, 9.dp.toFloat())
    }

    private fun buildAppShell() {
        window.statusBarColor = AndroidUi.CANVAS
        window.navigationBarColor = AndroidUi.NAV_PANEL
        appRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AndroidUi.CANVAS)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 60.dp
            setPadding(16.dp, 6.dp, 6.dp, 6.dp)
        }
        top.addView(AndroidUi.label(this, "Personal Music", 16f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(AndroidUi.iconAction(this, R.drawable.ic_search, "Search tracks, artists, albums and playlists", AndroidUi.PRIMARY_TEXT) {
            showDestination("search"); globalSearchInput.requestFocus()
        })
        top.addView(AndroidUi.iconAction(this, R.drawable.ic_user, "Open account settings", AndroidUi.COLLECTION_TEAL_FG) { showDestination("account") }.apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        })
        appRoot.addView(top)
        appStatus = AndroidUi.label(this, appStatusMessage, 12f, AndroidUi.SECONDARY_TEXT).apply {
            setPadding(16.dp, 0, 16.dp, 6.dp)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) = updateStatusLine()
            })
            setOnClickListener { appStatusMessage = "Connected to ${api.serverUrl()}"; text = appStatusMessage }
        }
        status = appStatus
        appRoot.addView(appStatus)
        updateStatusLine()
        appPageTitle = AndroidUi.pageTitle(this, "Home")
        appRoot.addView(appPageTitle)
        appPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appRoot.addView(appPage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        dockView = buildPlayerDock()
        appRoot.addView(dockView)
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4.dp, 0, 4.dp, 0)
            setBackgroundColor(AndroidUi.NAV_PANEL)
        }
        navButtons = listOf("home" to "Home", "library" to "Library", "playlists" to "Playlists", "downloads" to "Downloads").associate { (id, label) ->
            val button = AndroidUi.label(this, label, 11f, AndroidUi.SECONDARY_TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                minHeight = 60.dp
                setPadding(0, 9.dp, 0, 7.dp)
                isClickable = true
                isFocusable = true
                contentDescription = label
                setOnClickListener { showDestination(id) }
            }
            nav.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            id to button
        }
        appRoot.addView(nav)
        appShellVisible = true
        setContentView(appRoot)
        applySystemBarInsets(appRoot)
        updateDestinationChrome(activeDestination)
        renderDestination(activeDestination)
        updatePlaybackDock()
        uiHandler.removeCallbacks(playbackTicker)
        uiHandler.post(playbackTicker)
    }

    private fun buildPlayerDock(): View {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(AndroidUi.CONTENT)
            contentDescription = "Mini player"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 64.dp
            setPadding(12.dp, 4.dp, 4.dp, 4.dp)
        }
        val openNowPlaying = View.OnClickListener { if (controller?.currentMediaItem != null) showDestination("now_playing") }
        dockArt = LinearLayout(this).apply {
            addView(AndroidUi.artworkFallback(this@MainActivity, current = true))
            dockArtTrackId = null
            setOnClickListener(openNowPlaying)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        controls.addView(dockArt)
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        dockTrack = AndroidUi.label(this, "Nothing playing", 14f, bold = true)
        dockArtist = AndroidUi.label(this, "Choose a track to start listening", 12f, AndroidUi.SECONDARY_TEXT)
        listOf(dockTrack, dockArtist).forEach { line ->
            line.maxLines = 1
            line.ellipsize = android.text.TextUtils.TruncateAt.END
            line.isClickable = true
            line.isFocusable = true
            line.setOnClickListener(openNowPlaying)
            info.addView(line)
        }
        nowPlaying = dockTrack
        controls.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        dockFavorite = AndroidUi.iconAction(this, R.drawable.ic_heart, "Favorite") {
            val id = controller?.currentMediaItem?.mediaId ?: return@iconAction
            tracks.firstOrNull { it.id == id }?.let { setTrackFavorite(it, !it.favorite) }
        }
        controls.addView(dockFavorite)
        dockPlay = AndroidUi.iconAction(this, R.drawable.ic_play, "Play", AndroidUi.ACCENT) {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
        }
        controls.addView(dockPlay)
        dockNext = AndroidUi.iconAction(this, R.drawable.ic_next, "Next", AndroidUi.PRIMARY_TEXT) { controller?.seekToNextMediaItem() }
        controls.addView(dockNext)
        dock.addView(controls)
        dockProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressDrawable = android.graphics.drawable.ClipDrawable(
                android.graphics.drawable.ColorDrawable(AndroidUi.ACCENT), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL,
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        dock.addView(dockProgress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2.dp))
        return dock
    }

    /** Hides routine confirmations after a moment so pages do not start with a line of status text. */
    private fun updateStatusLine() {
        uiHandler.removeCallbacks(hideStatusLine)
        appStatus.visibility = if (appStatus.text.isBlank()) View.GONE else View.VISIBLE
        if (StatusLinePolicy.isRoutine(appStatus.text)) uiHandler.postDelayed(hideStatusLine, StatusLinePolicy.VISIBLE_MS)
    }

    private fun showDestination(destination: String) {
        activeDestination = destination
        if (!appShellVisible) buildAppShell()
        updateDestinationChrome(destination)
        renderDestination(destination)
    }

    private fun updateDestinationChrome(destination: String) {
        appPageTitle.text = when (destination) {
            "library" -> "Library"
            "search" -> "Search"
            "playlists" -> "Playlists"
            "downloads" -> "Downloads"
            "now_playing" -> "Now Playing"
            "audio_settings" -> "Equalizer & audio"
            "queue" -> "Queue"
            "statistics" -> "Statistics"
            "customize_home" -> "Customize Home"
            "home_collection" -> homeCollectionTitle
            "playlist_editor" -> playlists.firstOrNull { it.id == playlistEditorId }?.name ?: "Edit playlist"
            "account" -> "Settings & account"
            else -> "Home"
        }
        // Now Playing has the full controls, so the mini player would only repeat them.
        dockView.visibility = if (destination == "now_playing") View.GONE else View.VISIBLE
        navButtons.forEach { (id, button) ->
            val selected = id == destination
            button.setTextColor(if (selected) AndroidUi.ACCENT else AndroidUi.SECONDARY_TEXT)
            button.isSelected = selected
            val icon = when (id) {
                "library" -> R.drawable.ic_library
                "playlists" -> R.drawable.ic_list
                "downloads" -> R.drawable.ic_download
                else -> R.drawable.ic_home
            }
            button.setCompoundDrawablesWithIntrinsicBounds(null, AndroidUi.icon(this, icon, button.currentTextColor), null, null)
            button.compoundDrawablePadding = 3.dp
        }
    }

    private fun renderDestination(destination: String) {
        if (!appShellVisible) return
        val previousScrollY = if (renderedDestination == destination) {
            (appPage.getChildAt(0) as? ScrollView)?.scrollY ?: 0
        } else 0
        appPage.removeAllViews()
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = AndroidUi.pageFrame(this).apply {
            setPadding(16.dp, 2.dp, 16.dp, 18.dp)
        }
        scroll.addView(body)
        appPage.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        renderedDestination = destination
        if (previousScrollY > 0) {
            scroll.post {
                if (appShellVisible && activeDestination == destination && renderedDestination == destination) {
                    scroll.scrollTo(0, previousScrollY)
                }
            }
        }
        when (destination) {
            "library" -> renderLibrary(body)
            "search" -> renderGlobalSearch(body)
            "playlists" -> renderPlaylists(body)
            "downloads" -> renderDownloads(body)
            "now_playing" -> renderNowPlaying(body)
            "audio_settings" -> renderAudioSettings(body)
            "queue" -> renderQueue(body)
            "statistics" -> renderStatistics(body)
            "customize_home" -> renderHomeCustomization(body)
            "home_collection" -> renderHomeCollection(body)
            "playlist_editor" -> renderPlaylistEditor(body)
            "account" -> renderAccount(body)
            else -> renderHome(body)
        }
    }

    private fun renderHome(body: LinearLayout) {
        val favoriteCount = tracks.count { it.favorite }
        body.addView(AndroidUi.label(this, "${CountLabels.tracks(tracks.size)} · ${CountLabels.favorites(favoriteCount)} · ${CountLabels.playlists(playlists.size)}", 13f, AndroidUi.SECONDARY_TEXT).apply {
            setPadding(0, 0, 0, 12.dp)
        })

        if (!homeReady()) {
            val detail = homeError ?: if (homeLoadingFor == accountId) "Loading your saved Home sections…" else "Loading your saved Home sections…"
            body.addView(emptyState(if (homeError == null) "Your Home" else "Could not load Home", detail))
            if (homeError != null) body.addView(AndroidUi.action(this, "Retry Home refresh") { loadHomeData(force = true) })
            if (homeLoadingFor != accountId && homeError == null) loadHomeData()
            body.addView(AndroidUi.action(this, "Browse your library") { showDestination("library") })
            return
        }

        if (tracks.isEmpty()) {
            if (offlineMode) {
                body.addView(emptyState("No downloaded music", "Connect to your server to browse your library and import music from its website."))
                body.addView(AndroidUi.action(this, "Browse playlists") { showDestination("playlists") })
            } else {
                body.addView(emptyState("Your library is empty", "Import audio from the server website or create a playlist to get started."))
                body.addView(AndroidUi.action(this, "Open server website to import music") { openServerWebsite() })
                body.addView(AndroidUi.action(this, "Create a playlist") { promptCreatePlaylist() }.apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 7.dp }
                })
            }
            return
        }

        renderHomeShortcuts(body)
        val visibleSections = homeSections.filter(::homeSectionHasContent)
        if (visibleSections.isEmpty()) {
            body.addView(emptyState("Your Home is clear", "Choose sections and shortcuts in Account settings."))
            return
        }
        visibleSections.forEach { section -> renderHomeSection(body, section) }
    }

    private fun renderHomeShortcuts(body: LinearLayout) {
        val available = availableHomeShortcuts()
        val selected = HomeShortcutSelection.normalize(homeShortcuts, available)
        if (selected.isEmpty()) return
        selected.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { index, id ->
                val info = homeShortcutInfo(id) ?: return@forEachIndexed
                val symbol = homeShortcutSymbol(id)
                val tile = AndroidUi.card(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = 64.dp
                    setPadding(10.dp, 8.dp, 8.dp, 8.dp)
                    isClickable = true; isFocusable = true; contentDescription = "Open ${info.first}, ${CountLabels.tracks(info.second)}"
                    setOnClickListener { openHomeShortcut(id) }
                }
                tile.addView(AndroidUi.iconTile(this, symbol.first, symbol.second, symbol.third, sizeDp = 36))
                tile.addView(AndroidUi.trackIdentity(this, info.first, CountLabels.tracks(info.second)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (index > 0) leftMargin = 8.dp
                    bottomMargin = 8.dp
                })
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = 8.dp })
            body.addView(row)
        }
    }

    private fun homeShortcutSymbol(id: String): Triple<Int, Int, Int> = when {
        id == "section:favorites" || id == "section:forgotten_favorites" -> Triple(R.drawable.ic_heart, AndroidUi.COLLECTION_TEAL_BG, AndroidUi.COLLECTION_TEAL_FG)
        id == "section:recently_played" -> Triple(R.drawable.ic_clock, AndroidUi.COLLECTION_VIOLET_BG, AndroidUi.COLLECTION_VIOLET_FG)
        id == "section:recently_added" -> Triple(R.drawable.ic_music, AndroidUi.COLLECTION_GOLD_BG, AndroidUi.COLLECTION_GOLD_FG)
        id.startsWith("section:") -> Triple(R.drawable.ic_spark, AndroidUi.COLLECTION_TEAL_BG, AndroidUi.COLLECTION_TEAL_FG)
        else -> Triple(R.drawable.ic_list, AndroidUi.COLLECTION_VIOLET_BG, AndroidUi.COLLECTION_VIOLET_FG)
    }

    private fun availableHomeShortcuts(): Set<String> = HomeShortcutSelection.available(
        playlists.filter { it.kind == "manual" }.map { it.id },
        if (offlineMode) emptyList() else homeSmartPlaylists.map { it.id },
    ).filterTo(linkedSetOf()) { id -> (homeShortcutInfo(id)?.second ?: 0) > 0 }

    private fun homeSectionHasContent(section: String): Boolean = when (section) {
        "manual_playlists" -> playlists.any { playlist ->
            playlist.kind == "manual" && playlist.trackIds.any { id -> tracks.any { it.id == id } }
        }
        "smart_playlists" -> homeSmartPlaylists.any { it.pinned && it.count > 0 }
        else -> homeShortcutTracks(section).isNotEmpty()
    }

    private fun openServerWebsite() {
        if (offlineMode) {
            status.text = "Connect to your server to open its music website."
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(api.serverUrl())))
        } catch (_: Exception) {
            status.text = "No browser is available to open the server website."
        }
    }

    private fun homeShortcutInfo(id: String): Pair<String, Int>? = when {
        id.startsWith("section:") -> {
            val section = id.removePrefix("section:")
            val items = homeShortcutTracks(section)
            val total = statistics?.optJSONObject("home_collection_counts")?.optInt(section, items.size) ?: items.size
            homeSectionTitle(section) to total
        }
        id.startsWith("manual:") -> playlists.firstOrNull { it.kind == "manual" && it.id == id.removePrefix("manual:") }?.let { playlist ->
            playlist.name to playlist.trackIds.count { id -> tracks.any { it.id == id } }
        }
        id.startsWith("smart:") -> homeSmartPlaylists.firstOrNull { it.id == id.removePrefix("smart:") }?.let { it.name to it.count }
        else -> null
    }

    private fun homeShortcutTracks(section: String): List<Track> {
        if (offlineMode) return fallbackHomeTracks(section)
        val rows = statistics?.optJSONObject("home_collections")?.optJSONArray(section) ?: return emptyList()
        return (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.optString("video_id")?.let { id -> tracks.firstOrNull { it.id == id } }
        }
    }

    private fun openHomeShortcut(id: String) {
        when {
            id.startsWith("section:") -> {
                val section = id.removePrefix("section:")
                openHomeCollection(homeSectionTitle(section), homeShortcutTracks(section))
            }
            id.startsWith("manual:") -> {
                val playlist = playlists.firstOrNull { it.id == id.removePrefix("manual:") } ?: return
                openHomeCollection(playlist.name, playlist.trackIds.mapNotNull { trackId -> tracks.firstOrNull { it.id == trackId } })
            }
            id.startsWith("smart:") -> homeSmartPlaylists.firstOrNull { it.id == id.removePrefix("smart:") }?.let { openSmartPlaylist(it, play = false) }
        }
    }

    private fun playHomeShortcut(id: String) {
        when {
            id.startsWith("section:") -> {
                val section = id.removePrefix("section:")
                val items = homeShortcutTracks(section)
                playTracks(items, null, homeSectionTitle(section))
            }
            id.startsWith("manual:") -> {
                val playlist = playlists.firstOrNull { it.id == id.removePrefix("manual:") } ?: return
                val items = playlist.trackIds.mapNotNull { trackId -> tracks.firstOrNull { it.id == trackId } }
                playTracks(items, null, playlist.name)
            }
            id.startsWith("smart:") -> homeSmartPlaylists.firstOrNull { it.id == id.removePrefix("smart:") }?.let { openSmartPlaylist(it, play = true) }
        }
    }

    private fun homeReady(): Boolean = if (offlineMode) true else homePreferencesAccountId == accountId && statistics != null

    private fun renderHomeSection(body: LinearLayout, section: String) {
        if (section == "manual_playlists") {
            val manual = playlists.filter { playlist ->
                playlist.kind == "manual" && playlist.trackIds.any { id -> tracks.any { it.id == id } }
            }
            addSectionTitle(body, "Your playlists", CountLabels.of(manual.size, "manual playlist"))
            if (manual.isEmpty()) body.addView(emptyState("No personal playlists yet", "Create and edit playlists from the browser playlist builder."))
            manual.take(6).forEach { playlist ->
                val items = playlist.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
                body.addView(collectionRow(playlist.name, CountLabels.tracks(items.size), { openHomeCollection(playlist.name, items) }) { playTracks(items, null, playlist.name) })
            }
            return
        }
        if (section == "smart_playlists") {
            addSectionTitle(body, "Smart playlists")
            val pinnedSmartPlaylists = homeSmartPlaylists.filter { it.pinned && it.count > 0 }
            if (pinnedSmartPlaylists.isEmpty()) body.addView(emptyState("No smart playlists pinned", "Pin a saved smart playlist from Playlists to show it here."))
            pinnedSmartPlaylists.take(6).forEach { playlist ->
                val card = AndroidUi.card(this)
                card.addView(AndroidUi.label(this, playlist.name, 15f, bold = true))
                card.addView(AndroidUi.label(this, CountLabels.matchingTracks(playlist.count), 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 3.dp, 0, 8.dp) })
                val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                actions.addView(playCollectionAction(playlist.count) { openSmartPlaylist(playlist, play = true) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                actions.addView(AndroidUi.action(this, "View tracks") { openSmartPlaylist(playlist, play = false) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 8.dp }
                })
                card.addView(actions)
                body.addView(card)
            }
            return
        }
        val collections = statistics?.optJSONObject("home_collections")
        val rows = collections?.optJSONArray(section)
        val items = if (offlineMode) fallbackHomeTracks(section) else (0 until (rows?.length() ?: 0)).mapNotNull { index ->
            val id = rows?.optJSONObject(index)?.optString("video_id") ?: return@mapNotNull null
            tracks.firstOrNull { it.id == id }
        }
        val title = homeSectionTitle(section)
        val total = statistics?.optJSONObject("home_collection_counts")?.optInt(section, items.size) ?: items.size
        if (HomeSectionPresentation.usesTrackList(section)) {
            renderHomeTrackList(body, section, title, total, items)
            return
        }
        val featured = HomeSectionPresentation.isFeatured(section)
        val card = AndroidUi.card(this, if (featured) AndroidUi.ACTIVE else AndroidUi.CONTENT)
        card.addView(AndroidUi.label(this, title, 17f, bold = true))
        card.addView(AndroidUi.label(this, "${CountLabels.tracks(total)} in your collection", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 3.dp, 0, 8.dp) })
        if (items.isEmpty()) {
            card.addView(AndroidUi.label(this, homeSectionEmptyMessage(section), 13f, AndroidUi.SECONDARY_TEXT))
        } else {
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(AndroidUi.action(this, "Play mix", primary = true) { playTracks(items, null, title) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(AndroidUi.action(this, "View tracks") { openHomeCollection(title, items) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 8.dp }
            })
            card.addView(actions)
            items.take(3).forEach { track -> card.addView(trackRow(track, showDownload = false) { playTracks(items, track.id, title) }) }
        }
        body.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 9.dp })
    }

    private fun renderHomeTrackList(body: LinearLayout, section: String, title: String, total: Int, items: List<Track>) {
        val actions = if (items.isEmpty()) emptyList() else listOf(
            AndroidUi.iconAction(this, R.drawable.ic_play, "Play all in $title", AndroidUi.ACCENT) { playTracks(items, null, title) },
            AndroidUi.label(this, "View all", 13f, AndroidUi.SECONDARY_TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                minHeight = 48.dp
                setPadding(8.dp, 0, 4.dp, 0)
                isClickable = true; isFocusable = true; contentDescription = "View all in $title"
                setOnClickListener { openHomeCollection(title, items) }
            },
        )
        body.addView(AndroidUi.sectionHeader(this, title, CountLabels.tracks(total), actions))
        if (items.isEmpty()) body.addView(AndroidUi.label(this, homeSectionEmptyMessage(section), 13f, AndroidUi.SECONDARY_TEXT))
        items.take(4).forEach { track -> body.addView(homeTrackRow(track, items, title)) }
    }

    private fun homeTrackRow(track: Track, collection: List<Track>, collectionTitle: String): LinearLayout {
        val play = { playTracks(collection, track.id, collectionTitle) }
        val playing = controller?.currentMediaItem?.mediaId == track.id
        return listRow(
            trackArtwork(track.id, playing), track.title, AndroidUi.trackMeta(track.artist, track.durationSeconds), playing,
            "Play ${track.title} by ${track.artist} from $collectionTitle", play,
        ).apply {
            addView(AndroidUi.iconAction(this@MainActivity, R.drawable.ic_more, "More actions for ${track.title}") { showTrackActions(track, play) })
        }
    }

    /** The track's cover, with the music symbol until it is loaded or when there is none. */
    private fun trackArtwork(trackId: String, current: Boolean): View = AndroidUi.artworkFallback(this, current).also {
        artwork.show(it, trackId, 40.dp, 6.dp.toFloat())
    }

    /** Runs off the main thread. Covers saved on the phone also work offline. */
    private fun findArtwork(trackId: String): java.io.File? {
        val owner = accountId.ifBlank { return null }
        offlineStore.localArtwork(owner, trackId)?.let { return it }
        if (offlineMode) return null
        return tracks.firstOrNull { it.id == trackId }?.let { offlineStore.cacheArtwork(api, owner, it) }
    }

    /** One tappable line: symbol, two lines of text, then whatever buttons the caller adds. */
    private fun listRow(symbol: View, title: String, meta: String, current: Boolean, description: String, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = 56.dp
        setPadding(0, 5.dp, 0, 5.dp)
        background = AndroidUi.rowBackground(this@MainActivity)
        isClickable = true
        isFocusable = true
        contentDescription = description
        setOnClickListener { onClick() }
        addView(symbol)
        addView(AndroidUi.trackIdentity(this@MainActivity, title, meta, current), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun collectionRow(name: String, meta: String, onOpen: () -> Unit, onPlay: () -> Unit) = listRow(
        AndroidUi.iconTile(this, R.drawable.ic_list, AndroidUi.COLLECTION_VIOLET_BG, AndroidUi.COLLECTION_VIOLET_FG), name, meta, false, "Open $name", onOpen,
    ).apply {
        addView(AndroidUi.iconAction(this@MainActivity, R.drawable.ic_play, "Play $name", AndroidUi.ACCENT, onPlay))
    }

    private fun fallbackHomeTracks(section: String): List<Track> = when (section) {
        "favorites" -> tracks.filter { it.favorite }.take(8)
        "recently_played" -> tracks.filter { it.lastPlayedAt.isNotBlank() }.sortedByDescending { it.lastPlayedAt }.take(8)
        "frequently_played" -> tracks.sortedByDescending { it.playCount }.filter { it.playCount > 0 }.take(8)
        "rarely_played" -> tracks.filter { it.playCount in 1..2 }.sortedBy { it.lastPlayedAt }.take(8)
        "forgotten_favorites" -> tracks.filter { it.favorite }.sortedBy { it.lastPlayedAt }.take(8)
        "unplayed_tracks" -> tracks.filter { it.playCount == 0 }.take(8)
        "recently_added" -> tracks.take(8)
        else -> emptyList()
    }

    private fun homeSectionTitle(section: String): String = when (section) {
        "recently_played" -> "Recently played"
        "favorites" -> "Rediscover your favorites"
        "recently_added" -> "Recently added"
        "forgotten_favorites" -> "Forgotten favorites"
        "frequently_played" -> "Frequently played"
        "rarely_played" -> "Rarely played"
        "unplayed_tracks" -> "Unplayed music"
        else -> section.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    private fun playCollectionAction(trackCount: Int, onPlay: () -> Unit): TextView =
        AndroidUi.action(this, "Play", primary = trackCount > 0, onClick = onPlay).apply {
            isEnabled = trackCount > 0
            if (trackCount == 0) setTextColor(AndroidUi.SECONDARY_TEXT)
        }

    private fun homeSectionEmptyMessage(section: String): String = when (section) {
        "recently_played" -> "Tracks will appear here after you listen to them."
        "favorites", "forgotten_favorites" -> "Favorite tracks will appear here when available."
        "recently_added" -> "Newly added tracks will appear here."
        "frequently_played", "rarely_played" -> "More listening history is needed to build this collection."
        "unplayed_tracks" -> "Every track in this collection has listening history."
        else -> "No tracks are available in this collection."
    }

    private fun openHomeCollection(title: String, items: List<Track>) {
        homeCollectionTitle = title
        homeCollectionTracks = items
        showDestination("home_collection")
    }

    private fun openSmartPlaylist(playlist: SmartPlaylistSummary, play: Boolean) {
        val owner = accountId
        val server = api.serverUrl()
        appStatusMessage = "Loading ${playlist.name}…"
        status.text = appStatusMessage
        lifecycleScope.launch {
            try {
                val ids = withContext(Dispatchers.IO) { api.loadSmartPlaylistTrackIds(playlist.id) }
                if (owner != accountId || server != api.serverUrl()) return@launch
                val items = ids.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
                if (play) playTracks(items, null, playlist.name)
                else {
                    homeCollectionTitle = playlist.name
                    homeCollectionTracks = items
                    showDestination("home_collection")
                }
            } catch (error: Exception) {
                if (owner == accountId && server == api.serverUrl()) {
                    appStatusMessage = ConnectionErrors.message(error, "Could not open ${playlist.name}.")
                    status.text = appStatusMessage
                }
            }
        }
    }

    private fun renderHomeCollection(body: LinearLayout) {
        body.addView(AndroidUi.action(this, "Back to Home") { showDestination("home") })
        body.addView(playCollectionAction(homeCollectionTracks.size) { playTracks(homeCollectionTracks, null, homeCollectionTitle) }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp }
        })
        if (!offlineMode && homeCollectionTracks.isNotEmpty()) {
            body.addView(AndroidUi.action(this, "Download ${CountLabels.tracks(homeCollectionTracks.size)}", primary = true) {
                confirmDownloadTracks(homeCollectionTracks, "collection $homeCollectionTitle")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6.dp }
            })
        }
        if (homeCollectionTracks.isEmpty()) body.addView(emptyState("This collection is empty", "Return to Home and choose another collection."))
        homeCollectionTracks.forEach { track -> body.addView(trackRow(track, showDownload = !offlineMode) { playTracks(homeCollectionTracks, track.id, homeCollectionTitle) }) }
    }

    private fun renderHomeCustomization(body: LinearLayout) {
        if (offlineMode) {
            body.addView(emptyState("Connect to customize Home", "Home layout changes are saved to your account on the server."))
            return
        }
        if (!homeReady()) {
            body.addView(emptyState("Loading Home preferences", homeError ?: "Connect to load your account-specific sections."))
            if (homeError != null) body.addView(AndroidUi.action(this, "Retry Home refresh") { loadHomeData(force = true) })
            if (homeLoadingFor != accountId && homeError == null) loadHomeData()
            return
        }
        body.addView(AndroidUi.label(this, "Choose sections, change their order and configure automatic collection rules. Changes apply to this account when saved.", 13f, AndroidUi.SECONDARY_TEXT))
        addSectionTitle(body, "Quick access", "Choose up to ${HomeShortcutSelection.MAX_SHORTCUTS} collections for the top of Home.")
        body.addView(AndroidUi.action(this, "Choose shortcuts · ${pendingHomeShortcuts.size}/${HomeShortcutSelection.MAX_SHORTCUTS}") { showHomeShortcutPicker() }.apply {
            isEnabled = !homeSaving
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        body.addView(AndroidUi.action(this, "Use default shortcuts") {
            pendingHomeShortcuts = HomeShortcutSelection.defaultIds.toMutableList()
            renderDestination("customize_home")
        }.apply { isEnabled = !homeSaving && pendingHomeShortcuts != HomeShortcutSelection.defaultIds })
        body.addView(AndroidUi.action(this, if (homeSaving) "Saving Home…" else "Save Home layout", primary = true) { saveHomeLayout() }.apply {
            isEnabled = !homeSaving
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10.dp }
        })
        body.addView(AndroidUi.action(this, "Cancel") {
            if (homeSaving) return@action
            pendingHomeSections.clear()
            pendingHomeSections.addAll(homeSections)
            pendingHomeShortcuts = homeShortcuts.toMutableList()
            pendingHomeRuleChanges.clear()
            showDestination("home")
        }.apply { isEnabled = !homeSaving })
        val all = HomeSectionSelection.ids
        (pendingHomeSections.toList() + all.filterNot { it in pendingHomeSections }).forEach { id ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val enabled = id in pendingHomeSections
            row.addView(CheckBox(this).apply {
                text = homeSectionTitle(id); setTextColor(AndroidUi.PRIMARY_TEXT); isChecked = enabled; isEnabled = !homeSaving
                setOnCheckedChangeListener { _, checked ->
                    val updated = HomeSectionSelection.toggle(pendingHomeSections, id, checked)
                    pendingHomeSections.clear()
                    pendingHomeSections.addAll(updated)
                    renderDestination("customize_home")
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val index = pendingHomeSections.indexOf(id)
            if (enabled) {
                row.addView(AndroidUi.action(this, "Up") { moveHomeSection(id, -1) }.apply { isEnabled = !homeSaving && index > 0 })
                row.addView(AndroidUi.action(this, "Down") { moveHomeSection(id, 1) }.apply { isEnabled = !homeSaving && index < pendingHomeSections.lastIndex; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 5.dp } })
            }
            body.addView(row)
            if (id in HomeSectionSelection.ruleIds) {
                val rules = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val state = when {
                    pendingHomeRuleChanges.isRestore(id) -> "Rules · server preset"
                    pendingHomeRuleChanges.hasChange(id) -> "Rules · edited"
                    homeRules[id] != homeDefaultRules[id] -> "Rules · customized"
                    else -> "Rules · preset"
                }
                rules.addView(AndroidUi.action(this, state) { editHomeSectionRules(id) }.apply { isEnabled = !homeSaving }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                rules.addView(AndroidUi.action(this, "Use preset") {
                    pendingHomeRuleChanges.restorePreset(id)
                    renderDestination("customize_home")
                }.apply {
                    isEnabled = !homeSaving && !pendingHomeRuleChanges.isRestore(id) && (pendingHomeRuleChanges.hasChange(id) || homeRules[id] != homeDefaultRules[id])
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp }
                })
                body.addView(rules)
            }
            body.addView(AndroidUi.divider(this))
        }
    }

    private fun showHomeShortcutPicker() {
        val available = availableHomeShortcuts()
        val options = buildList {
            HomeShortcutSelection.sectionIds.forEach { id -> add("section:$id" to homeSectionTitle(id)) }
            playlists.filter { it.kind == "manual" }.sortedBy { it.name.lowercase() }.forEach { add("manual:${it.id}" to it.name) }
            if (!offlineMode) homeSmartPlaylists.sortedBy { it.name.lowercase() }.forEach { add("smart:${it.id}" to it.name) }
        }.filter { it.first in available }
        var draft = HomeShortcutSelection.normalize(pendingHomeShortcuts, available)
        val checked = BooleanArray(options.size) { index -> options[index].first in draft }
        AlertDialog.Builder(this)
            .setTitle("Choose up to ${HomeShortcutSelection.MAX_SHORTCUTS} shortcuts")
            .setMultiChoiceItems(options.map { it.second }.toTypedArray(), checked) { dialog, index, enabled ->
                val id = options.getOrNull(index)?.first ?: return@setMultiChoiceItems
                val updated = HomeShortcutSelection.toggle(draft, id, enabled, available)
                if (enabled && id !in draft && updated == draft) {
                    (dialog as? AlertDialog)?.listView?.setItemChecked(index, false)
                    status.text = "Home supports up to ${HomeShortcutSelection.MAX_SHORTCUTS} quick shortcuts."
                } else draft = updated
            }
            .setPositiveButton("Apply") { _, _ ->
                pendingHomeShortcuts = HomeShortcutSelection.normalize(draft, available).toMutableList()
                renderDestination("customize_home")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun editHomeSectionRules(sectionId: String) {
        val current = pendingHomeRuleChanges.rulesForEditing(sectionId, homeRules, homeDefaultRules)
        if (current == null) {
            appStatusMessage = "The server did not provide rules for ${homeSectionTitle(sectionId)}."
            status.text = appStatusMessage
            return
        }
        NativeSmartRuleEditorDialog(
            this,
            playlists,
            "",
            JSONObject(current),
            titleOverride = "Configure ${homeSectionTitle(sectionId)}",
            requireName = false,
        ) { _, editedRules ->
            pendingHomeRuleChanges.edit(sectionId, editedRules.toString())
            renderDestination("customize_home")
        }.show()
    }

    private fun homeRuleMap(value: JSONObject?): Map<String, String> = value?.keys()?.asSequence()
        ?.mapNotNull { id -> value.optJSONObject(id)?.let { id to it.toString() } }
        ?.toMap()
        ?: emptyMap()

    private fun moveHomeSection(id: String, delta: Int) {
        val reordered = HomeSectionSelection.move(pendingHomeSections, id, delta)
        if (reordered == pendingHomeSections) return
        pendingHomeSections.clear()
        pendingHomeSections.addAll(reordered)
        renderDestination("customize_home")
    }

    private fun loadHomeData(force: Boolean = false) {
        if (offlineMode || accountId.isBlank()) return
        if (!force && homePreferencesAccountId == accountId && statistics != null) return
        if (homeLoadingFor == accountId) return
        val owner = accountId
        val server = api.serverUrl()
        val generation = ++homeRequestGeneration
        homeLoadingFor = owner
        homeError = null
        if (appShellVisible) renderDestination(activeDestination)
        lifecycleScope.launch {
            try {
                val (stats, preferences, smart) = withContext(Dispatchers.IO) {
                    Triple(api.loadStatistics(), api.loadHomePreferences(), api.loadSmartPlaylists())
                }
                if (generation != homeRequestGeneration || owner != accountId || server != api.serverUrl()) return@launch
                statistics = stats
                statisticsAccountId = owner
                statisticsServerUrl = server
                homeSmartPlaylists = smart
                val stored = preferences.optJSONArray("home_sections") ?: org.json.JSONArray()
                homeSections = HomeSectionSelection.normalize(List(stored.length()) { stored.optString(it) }).toMutableList()
                val savedShortcuts = preferences.optJSONArray("home_shortcuts")
                val shortcutIds = if (savedShortcuts == null) HomeShortcutSelection.defaultIds else List(savedShortcuts.length()) { savedShortcuts.optString(it) }
                val availableShortcuts = HomeShortcutSelection.available(playlists.filter { it.kind == "manual" }.map { it.id }, smart.map { it.id })
                homeShortcuts = HomeShortcutSelection.normalize(shortcutIds, availableShortcuts)
                homeRules = homeRuleMap(preferences.optJSONObject("home_rules"))
                homeDefaultRules = homeRuleMap(preferences.optJSONObject("home_default_rules"))
                homePreferencesAccountId = owner
                pendingHomeSections.clear()
                pendingHomeSections.addAll(homeSections)
                pendingHomeShortcuts = homeShortcuts.toMutableList()
                pendingHomeRuleChanges.clear()
                homeError = null
            } catch (error: Exception) {
                if (generation == homeRequestGeneration && owner == accountId) homeError = ConnectionErrors.message(error, "Could not load your Home collections.")
            } finally {
                if (generation == homeRequestGeneration) homeLoadingFor = null
                if (generation == homeRequestGeneration && appShellVisible && activeDestination in setOf("home", "customize_home", "playlists", "search") && owner == accountId) renderDestination(activeDestination)
            }
        }
    }

    private fun saveHomeLayout() {
        if (offlineMode || accountId.isBlank() || homeSaving) return
        val owner = accountId
        val server = api.serverUrl()
        val requested = pendingHomeSections.toList()
        val requestedShortcuts = pendingHomeShortcuts.toList()
        val requestedRuleChanges = pendingHomeRuleChanges.snapshot()
        homeSaving = true
        renderDestination("customize_home")
        appStatusMessage = "Saving Home layout…"
        status.text = appStatusMessage
        lifecycleScope.launch {
            try {
                val preferences = withContext(Dispatchers.IO) { api.saveHomeSections(requested, requestedRuleChanges, requestedShortcuts) }
                if (owner != accountId || server != api.serverUrl()) return@launch
                val saved = preferences.optJSONArray("home_sections") ?: org.json.JSONArray()
                homeSections = MutableList(saved.length()) { saved.optString(it) }
                val savedShortcuts = preferences.optJSONArray("home_shortcuts") ?: org.json.JSONArray()
                homeShortcuts = MutableList(savedShortcuts.length()) { savedShortcuts.optString(it) }
                homeRules = homeRuleMap(preferences.optJSONObject("home_rules"))
                homeDefaultRules = homeRuleMap(preferences.optJSONObject("home_default_rules"))
                pendingHomeSections.clear()
                pendingHomeSections.addAll(homeSections)
                pendingHomeShortcuts = homeShortcuts.toMutableList()
                pendingHomeRuleChanges.clear()
                homePreferencesAccountId = owner
                homeError = null
                appStatusMessage = "Home layout saved."
                loadHomeData(force = true)
                showDestination("home")
            } catch (error: Exception) {
                appStatusMessage = ConnectionErrors.message(error, "Could not save your Home layout.")
                status.text = appStatusMessage
            } finally {
                homeSaving = false
                if (owner == accountId && server == api.serverUrl() && activeDestination == "customize_home") renderDestination("customize_home")
            }
        }
    }

    private fun renderLibrary(body: LinearLayout) {
        librarySummary = AndroidUi.label(this, "", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(2.dp, 0, 0, 8.dp) }
        body.addView(librarySummary)
        libraryDownloadAction = AndroidUi.action(this, "", primary = true) {}.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 8.dp
            }
        }
        body.addView(checkNotNull(libraryDownloadAction))
        updateLibraryDownloadAction()
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("tracks" to "Tracks", "artists" to "Artists", "albums" to "Albums", "tags" to "Tags").forEach { (id, label) ->
            modes.addView(AndroidUi.tab(this, label, selected = libraryMode == id) {
                libraryMode = id
                selectedLibraryGroup = null
                selectedTag = null
                renderDestination("library")
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        body.addView(modes, matchWrap())
        detach(searchInput); detach(filters); detach(songs)
        body.addView(searchInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 12.dp; bottomMargin = 4.dp })
        filters = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(filters, matchWrap())
        libraryActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        body.addView(libraryActions, matchWrap().apply { topMargin = 8.dp; bottomMargin = 4.dp })
        body.addView(songs, matchWrap())
        if (!offlineMode && tracks.isNotEmpty() && (libraryMode == "tracks" || selectedLibraryGroup != null)) {
            body.addView(AndroidUi.label(this, "Swipe a track right to favorite it, or left to remove it from your library.", 12f, AndroidUi.SECONDARY_TEXT).apply {
                setPadding(0, 12.dp, 0, 0)
            })
        }
        showLibraryActions()
        showFilters()
        showTracks()
    }

    private fun renderGlobalSearch(body: LinearLayout) {
        globalSearchInput = EditText(this).apply {
            hint = "Search tracks, artists, albums and playlists"
            setSingleLine()
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setText(globalSearchQuery)
            setTextColor(AndroidUi.PRIMARY_TEXT)
            setHintTextColor(AndroidUi.SECONDARY_TEXT)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    globalSearchQuery = s?.toString().orEmpty()
                    renderGlobalSearchResults()
                    scheduleRecentSearchSave(globalSearchQuery)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        body.addView(globalSearchInput, matchWrap())
        body.addView(AndroidUi.label(this, "Searches only music and playlists already authorized for this account.", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(2.dp, 5.dp, 2.dp, 7.dp) })
        globalSearchResults = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(globalSearchResults, matchWrap())
        renderGlobalSearchResults()
        if (!offlineMode && homePreferencesAccountId != accountId && homeLoadingFor != accountId) loadHomeData()
    }

    private fun renderGlobalSearchResults() {
        if (!::globalSearchResults.isInitialized) return
        globalSearchResults.removeAllViews()
        val query = globalSearchQuery.trim()
        if (query.isBlank()) {
            val recent = readRecentSearches()
            if (recent.isEmpty()) {
                globalSearchResults.addView(emptyState("Search your music", "Find tracks, artists, albums and saved playlists."))
            } else {
                val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                heading.addView(AndroidUi.label(this, "Recent searches", 15f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                heading.addView(AndroidUi.action(this, "Clear all") { clearRecentSearches() })
                globalSearchResults.addView(heading)
                recent.forEach { recentQuery ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    row.addView(AndroidUi.action(this, recentQuery) { globalSearchInput.setText(recentQuery); globalSearchInput.setSelection(recentQuery.length) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(AndroidUi.action(this, "×") { removeRecentSearch(recentQuery) }.apply {
                        contentDescription = "Remove recent search $recentQuery"
                        minWidth = 48.dp
                    })
                    globalSearchResults.addView(row)
                }
            }
            return
        }
        val matchingTracks = GlobalSearchModel.tracks(tracks, query)
        addSectionTitle(globalSearchResults, "Tracks", "${matchingTracks.size} matches")
        if (matchingTracks.isEmpty()) globalSearchResults.addView(emptyState("No matching tracks", "Try a different title, artist, album or personal tag."))
        matchingTracks.take(30).forEach { track ->
            globalSearchResults.addView(trackRow(track, showDownload = !offlineMode) { playTracks(matchingTracks, track.id, "Search results") })
        }
        if (matchingTracks.size > 30) globalSearchResults.addView(AndroidUi.label(this, "Showing the first 30 tracks.", 12f, AndroidUi.SECONDARY_TEXT))

        val artists = GlobalSearchModel.groups(LibraryBrowserModel.artists(matchingTracks), query)
        addSectionTitle(globalSearchResults, "Artists", "${artists.size} matches")
        if (artists.isEmpty()) globalSearchResults.addView(AndroidUi.label(this, "No matching artists.", 13f, AndroidUi.SECONDARY_TEXT))
        artists.take(10).forEach { group -> addGlobalSearchGroup(group, "artist") }

        val albums = GlobalSearchModel.groups(LibraryBrowserModel.albums(matchingTracks), query)
        addSectionTitle(globalSearchResults, "Albums", "${albums.size} matches")
        if (albums.isEmpty()) globalSearchResults.addView(AndroidUi.label(this, "No matching albums.", 13f, AndroidUi.SECONDARY_TEXT))
        albums.take(10).forEach { group -> addGlobalSearchGroup(group, "album") }

        val matchingPlaylists = GlobalSearchModel.playlists(playlists, query)
        val smartPlaylistsReady = !offlineMode && homePreferencesAccountId == accountId && homeError == null
        val matchingSmart = if (!smartPlaylistsReady) emptyList() else homeSmartPlaylists.filter { it.name.contains(query, ignoreCase = true) }
        addSectionTitle(globalSearchResults, "Playlists", "${matchingPlaylists.size + matchingSmart.size} matches")
        if (homeLoadingFor == accountId && homePreferencesAccountId != accountId && !offlineMode) {
            globalSearchResults.addView(AndroidUi.label(this, "Checking saved smart playlists…", 13f, AndroidUi.SECONDARY_TEXT))
        } else if (homeError != null && homePreferencesAccountId != accountId && !offlineMode) {
            globalSearchResults.addView(AndroidUi.label(this, "Saved smart playlists unavailable · ${homeError}", 13f, AndroidUi.SECONDARY_TEXT))
            globalSearchResults.addView(AndroidUi.action(this, "Retry") { loadHomeData(force = true) })
        }
        if (matchingPlaylists.isEmpty() && matchingSmart.isEmpty() && (offlineMode || smartPlaylistsReady)) {
            globalSearchResults.addView(AndroidUi.label(this, "No matching playlists.", 13f, AndroidUi.SECONDARY_TEXT))
        }
        matchingPlaylists.take(10).forEach { playlist ->
            val ordered = playlist.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(AndroidUi.label(this, "${playlist.name} · ${CountLabels.tracks(ordered.size)}", 14f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(AndroidUi.action(this, "Open") { selectedPlaylistId = playlist.id; showDestination("playlists") })
            row.addView(AndroidUi.action(this, "Play") { playTracks(ordered, null, playlist.name) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 5.dp } })
            globalSearchResults.addView(row)
            globalSearchResults.addView(AndroidUi.divider(this))
        }
        matchingSmart.take(10).forEach { smart ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(AndroidUi.label(this, "${smart.name} · ${CountLabels.tracks(smart.count)}", 14f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(AndroidUi.action(this, "View") { openSmartPlaylist(smart, play = false) })
            row.addView(AndroidUi.action(this, "Play") { openSmartPlaylist(smart, play = true) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 5.dp } })
            globalSearchResults.addView(row)
            globalSearchResults.addView(AndroidUi.divider(this))
        }
    }

    private fun addGlobalSearchGroup(group: LibraryEntityGroup, mode: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(AndroidUi.label(this, "${group.name} · ${CountLabels.tracks(group.tracks.size)}", 14f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(AndroidUi.action(this, "Browse") {
            libraryMode = if (mode == "artist") "artists" else "albums"
            selectedTag = null
            selectedLibraryGroup = group
            searchInput.setText("")
            showDestination("library")
        })
        row.addView(AndroidUi.action(this, "Play") { playTracks(group.tracks, null, group.name) }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 5.dp }
        })
        globalSearchResults.addView(row)
        globalSearchResults.addView(AndroidUi.divider(this))
    }

    private fun recentSearchPreferenceKey(): String = "global_search:${api.serverUrl().trim()}:$accountId"

    private fun readRecentSearches(): List<String> {
        if (accountId.isBlank()) return emptyList()
        val encoded = getSharedPreferences("personal_music_searches", MODE_PRIVATE)
            .getString(recentSearchPreferenceKey(), "[]") ?: "[]"
        return runCatching {
            val values = JSONArray(encoded)
            RecentSearchPolicy.add((0 until values.length()).mapNotNull { values.optString(it).takeIf(String::isNotBlank) }, "")
        }.getOrDefault(emptyList())
    }

    private fun writeRecentSearches(queries: List<String>) {
        if (accountId.isBlank()) return
        val json = JSONArray().apply { queries.forEach(::put) }.toString()
        getSharedPreferences("personal_music_searches", MODE_PRIVATE).edit()
            .putString(recentSearchPreferenceKey(), json).apply()
    }

    private fun scheduleRecentSearchSave(query: String) {
        recentSearchSaveRunnable?.let(uiHandler::removeCallbacks)
        recentSearchSaveRunnable = null
        if (accountId.isBlank() || query.isBlank()) return
        val owner = accountId
        val server = api.serverUrl()
        lateinit var pending: Runnable
        pending = Runnable {
            if (owner == accountId && server == api.serverUrl()) {
                writeRecentSearches(RecentSearchPolicy.add(readRecentSearches(), query))
            }
            if (recentSearchSaveRunnable === pending) recentSearchSaveRunnable = null
        }
        recentSearchSaveRunnable = pending
        uiHandler.postDelayed(pending, 700L)
    }

    private fun removeRecentSearch(query: String) {
        writeRecentSearches(RecentSearchPolicy.remove(readRecentSearches(), query))
        renderGlobalSearchResults()
    }

    private fun clearRecentSearches() {
        writeRecentSearches(emptyList())
        renderGlobalSearchResults()
    }

    private fun renderPlaylists(body: LinearLayout) {
        body.addView(AndroidUi.label(this, "${playlists.size} collections", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(2.dp, 0, 0, 8.dp) })
        if (!offlineMode && homePreferencesAccountId != accountId && homeLoadingFor != accountId) loadHomeData()
        if (!offlineMode) {
            val create = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            create.addView(AndroidUi.action(this, "+ Manual", primary = true) { promptCreatePlaylist() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            create.addView(AndroidUi.action(this, "+ Smart", primary = true) { openSmartPlaylistEditor(null) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 7.dp }
            })
            body.addView(create)
        }
        addSectionTitle(body, "Manual playlists", CountLabels.playlists(playlists.count { it.kind == "manual" }))
        if (playlists.isEmpty()) body.addView(emptyState("No manual playlists", "Create one here or use an imported playlist from your library."))
        playlists.sortedBy { it.name.lowercase() }.forEach { playlist ->
            val ordered = playlist.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
            val selected = selectedPlaylistId == playlist.id
            val card = AndroidUi.card(this, if (selected) AndroidUi.CURRENT else AndroidUi.CONTENT)
            val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val name = AndroidUi.label(this, playlist.name, 16f, bold = true).apply {
                isClickable = true; isFocusable = true; contentDescription = "Open ${playlist.name}"
                setOnClickListener { selectedPlaylistId = if (selected) null else playlist.id; renderDestination("playlists") }
            }
            heading.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            heading.addView(AndroidUi.label(this, "${CountLabels.tracks(ordered.size)} · ${DurationSummary.fromSeconds(ordered.map { it.durationSeconds }).label}", 12f, AndroidUi.SECONDARY_TEXT))
            card.addView(heading)
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 10.dp, 0, 0) }
            actions.addView(AndroidUi.action(this, "Play") { playTracks(ordered, null, playlist.name) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!offlineMode && playlist.kind == "manual") actions.addView(AndroidUi.action(this, "Edit") { openPlaylistEditor(playlist) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 8.dp }
            })
            val pendingSyncKey = "$accountId:${playlist.id}"
            if (!offlineMode) actions.addView(AndroidUi.action(this, if (pendingSyncKey in pendingPlaylistSyncIds) "Updating offline sync…" else if (offlineStore.isPlaylistSyncEnabled(accountId, playlist.id)) "Offline · on" else "Keep offline") {
                togglePlaylistSync(playlist)
            }.apply {
                isEnabled = pendingSyncKey !in pendingPlaylistSyncIds
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 8.dp }
            })
            card.addView(actions)
            if (selected) {
                card.addView(AndroidUi.divider(this))
                if (ordered.isEmpty()) card.addView(emptyState("This playlist is empty", "Add tracks from the browser playlist builder."))
                else {
                    if (!offlineMode) card.addView(AndroidUi.action(this, "Download ${CountLabels.tracks(ordered.size)}", primary = true) {
                        confirmDownloadTracks(ordered, "playlist ${playlist.name}")
                    }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 5.dp; bottomMargin = 7.dp } })
                    ordered.forEach { track -> card.addView(trackRow(track, showDownload = false) { playTracks(ordered, track.id, playlist.name) }) }
                }
            }
            body.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10.dp })
        }
        if (!offlineMode) {
            addSectionTitle(body, "Smart playlists", "Saved account rules")
            when {
                homeLoadingFor == accountId && homePreferencesAccountId != accountId -> body.addView(emptyState("Loading smart playlists", "Loading your saved rules from the server."))
                homeError != null && homePreferencesAccountId != accountId -> {
                    body.addView(emptyState("Smart playlists unavailable", homeError.orEmpty()))
                    body.addView(AndroidUi.action(this, "Retry") { loadHomeData(force = true) })
                }
                homeSmartPlaylists.isEmpty() -> body.addView(emptyState("No smart playlists yet", "Create a smart playlist from a nested rule set."))
                else -> homeSmartPlaylists.sortedBy { it.name.lowercase() }.forEach { smart ->
                    val card = AndroidUi.card(this)
                    card.addView(AndroidUi.label(this, smart.name, 16f, bold = true))
                    card.addView(AndroidUi.label(this, "${CountLabels.matchingTracks(smart.count)}${if (smart.pinned) " · pinned on Home" else ""}", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 3.dp, 0, 8.dp) })
                    val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    actions.addView(AndroidUi.action(this, "Play", primary = true) { openSmartPlaylist(smart, play = true) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    actions.addView(AndroidUi.action(this, "View") { openSmartPlaylist(smart, play = false) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5.dp }
                    })
                    actions.addView(AndroidUi.action(this, "Edit") { openSmartPlaylistEditor(smart) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5.dp }
                    })
                    actions.addView(AndroidUi.action(this, "More") { showSmartPlaylistActions(smart) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5.dp }
                    })
                    card.addView(actions)
                    body.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 9.dp })
                }
            }
        }
    }

    private fun openSmartPlaylistEditor(playlist: SmartPlaylistSummary?) {
        if (offlineMode) return
        val initialRules = playlist?.rules ?: JSONObject().put("logic", "and").put("rules", org.json.JSONArray()).put("limit", 500)
        runCatching {
            NativeSmartRuleEditorDialog(this, playlists, playlist?.name.orEmpty(), initialRules) { name, rules ->
                val owner = accountId
                val server = api.serverUrl()
                status.text = if (playlist == null) "Creating smart playlist…" else "Saving smart playlist…"
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (playlist == null) api.createSmartPlaylist(name, rules)
                            else api.updateSmartPlaylist(playlist.id, name, rules)
                        }
                        if (owner != accountId || server != api.serverUrl()) return@launch
                        status.text = if (playlist == null) "Created $name." else "Saved $name."
                        loadHomeData(force = true)
                    } catch (error: Exception) {
                        if (owner == accountId && server == api.serverUrl()) status.text = ConnectionErrors.message(error, "Could not save smart playlist.")
                    }
                }
            }.show()
        }.onFailure { error -> status.text = ConnectionErrors.message(error, "Could not open smart playlist rules.") }
    }

    private fun showSmartPlaylistActions(playlist: SmartPlaylistSummary) {
        val actions = arrayOf(if (playlist.pinned) "Unpin from Home" else "Pin on Home", "Delete")
        AlertDialog.Builder(this).setTitle(playlist.name).setItems(actions) { _, index ->
            when (index) {
                0 -> updateSmartPlaylistPin(playlist, !playlist.pinned)
                1 -> AlertDialog.Builder(this).setTitle("Delete smart playlist?")
                    .setMessage("This deletes the saved rules from your account. It does not delete any tracks or audio files.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ -> deleteSmartPlaylist(playlist) }
                    .show()
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun updateSmartPlaylistPin(playlist: SmartPlaylistSummary, pinned: Boolean) {
        val owner = accountId
        val server = api.serverUrl()
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { api.setSmartPlaylistPinned(playlist.id, pinned) }
                if (owner != accountId || server != api.serverUrl()) return@launch
                status.text = if (pinned) "Pinned ${playlist.name} on Home." else "Unpinned ${playlist.name}."
                loadHomeData(force = true)
            } catch (error: Exception) { if (owner == accountId && server == api.serverUrl()) status.text = ConnectionErrors.message(error, "Could not update smart playlist.") }
        }
    }

    private fun deleteSmartPlaylist(playlist: SmartPlaylistSummary) {
        val owner = accountId
        val server = api.serverUrl()
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { api.deleteSmartPlaylist(playlist.id) }
                if (owner != accountId || server != api.serverUrl()) return@launch
                status.text = "Deleted ${playlist.name}."
                loadHomeData(force = true)
            } catch (error: Exception) { if (owner == accountId && server == api.serverUrl()) status.text = ConnectionErrors.message(error, "Could not delete smart playlist.") }
        }
    }

    private fun promptCreatePlaylist() {
        if (offlineMode) return
        val input = EditText(this).apply { hint = "Playlist name"; setSingleLine(); setTextColor(AndroidUi.PRIMARY_TEXT); setHintTextColor(AndroidUi.SECONDARY_TEXT) }
        AlertDialog.Builder(this).setTitle("Create playlist").setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) { status.text = "Enter a playlist name."; return@setPositiveButton }
                lifecycleScope.launch {
                    try {
                        val id = withContext(Dispatchers.IO) { api.createManualPlaylist(name) }
                        val created = MusicPlaylist(id, name, emptyList(), "manual")
                        playlists = playlists + created
                        status.text = "Created $name."
                        openPlaylistEditor(created)
                    } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Could not create playlist.") }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun openPlaylistEditor(playlist: MusicPlaylist) {
        playlistEditorId = playlist.id
        playlistEditorPane = "available"
        playlistEditorQuery = ""
        selectedEditorTrackIds.clear()
        showDestination("playlist_editor")
    }

    private fun renderPlaylistEditor(body: LinearLayout) {
        val playlist = playlists.firstOrNull { it.id == playlistEditorId && it.kind == "manual" }
        if (playlist == null) {
            body.addView(emptyState("Playlist unavailable", "Return to Playlists and open a manual playlist."))
            body.addView(AndroidUi.action(this, "Back to Playlists") { showDestination("playlists") })
            return
        }
        val back = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        back.addView(AndroidUi.action(this, "Back") { showDestination("playlists") }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        back.addView(AndroidUi.action(this, "Done") { showDestination("playlists") }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp } })
        body.addView(back)
        val playlistDurations = playlist.trackIds.map { id -> tracks.firstOrNull { it.id == id }?.durationSeconds ?: 0L }
        body.addView(AndroidUi.label(this, "${CountLabels.tracks(playlist.trackIds.size)} · ${DurationSummary.fromSeconds(playlistDurations).label}", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(2.dp, 8.dp, 2.dp, 8.dp) })
        val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        heading.addView(AndroidUi.action(this, "Rename") { promptRenamePlaylist(playlist) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heading.addView(AndroidUi.action(this, "Play all", primary = true) {
            val ordered = playlist.trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
            playTracks(ordered, null, playlist.name)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 7.dp } })
        body.addView(heading)
        if (PlaybackService.isPlaylistPreviewActive()) {
            body.addView(AndroidUi.action(this, "Stop playlist preview") {
                if (PlaybackService.stopPlaylistPreview()) status.text = "Preview stopped. Your previous playback session was restored."
                renderDestination("playlist_editor")
            }.apply { contentDescription = "Stop playlist preview" })
        }

        if (isWidePlaylistEditorLayout()) {
            playlistEditorWideLayout = true
            val panes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val availablePane = AndroidUi.card(this, AndroidUi.NAV_PANEL, 9f).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            availablePane.addView(AndroidUi.label(this, "Available tracks", 16f, bold = true))
            playlistEditorSearch = EditText(this).apply {
                hint = "Search music to add"
                contentDescription = "Search available music"
                setSingleLine()
                setText(playlistEditorQuery)
                setTextColor(AndroidUi.PRIMARY_TEXT); setHintTextColor(AndroidUi.SECONDARY_TEXT)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        playlistEditorQuery = s?.toString().orEmpty()
                        renderPlaylistEditorContent()
                    }
                    override fun afterTextChanged(s: Editable?) = Unit
                })
            }
            availablePane.addView(playlistEditorSearch, matchWrap())
            playlistEditorAddButton = AndroidUi.action(this, "Add ${selectedEditorTrackIds.size} selected", primary = selectedEditorTrackIds.isNotEmpty()) {
                addSelectedToPlaylist(playlist)
            }.apply { isEnabled = selectedEditorTrackIds.isNotEmpty() && !playlistEditorBusy }
            availablePane.addView(playlistEditorAddButton, matchWrap())
            playlistEditorAvailableContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            availablePane.addView(playlistEditorAvailableContent)

            val playlistPane = AndroidUi.card(this, AndroidUi.NAV_PANEL, 9f).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 10.dp }
            }
            playlistPane.addView(AndroidUi.label(this, "Playlist tracks · ${playlist.trackIds.size}", 16f, bold = true))
            playlistEditorPlaylistContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            playlistPane.addView(playlistEditorPlaylistContent)
            panes.addView(availablePane)
            panes.addView(playlistPane)
            body.addView(panes, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10.dp })
            playlistEditorContent = playlistEditorAvailableContent
            renderPlaylistEditorContent()
            return
        }
        playlistEditorWideLayout = false

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 9.dp, 0, 9.dp) }
        tabs.addView(AndroidUi.action(this, "Available", primary = playlistEditorPane == "available") {
            playlistEditorPane = "available"; renderDestination("playlist_editor")
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tabs.addView(AndroidUi.action(this, "Playlist · ${playlist.trackIds.size}", primary = playlistEditorPane == "playlist") {
            playlistEditorPane = "playlist"; renderDestination("playlist_editor")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 7.dp } })
        body.addView(tabs)

        if (playlistEditorPane == "available") {
            playlistEditorSearch = EditText(this).apply {
                hint = "Search music to add"
                contentDescription = "Search available music"
                setSingleLine()
                setText(playlistEditorQuery)
                setTextColor(AndroidUi.PRIMARY_TEXT); setHintTextColor(AndroidUi.SECONDARY_TEXT)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { playlistEditorQuery = s?.toString().orEmpty(); renderPlaylistEditorContent() }
                    override fun afterTextChanged(s: Editable?) = Unit
                })
            }
            body.addView(playlistEditorSearch, matchWrap())
            playlistEditorAddButton = AndroidUi.action(this, "Add ${selectedEditorTrackIds.size} selected", primary = selectedEditorTrackIds.isNotEmpty()) { addSelectedToPlaylist(playlist) }.apply {
                isEnabled = selectedEditorTrackIds.isNotEmpty() && !playlistEditorBusy
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6.dp }
            }
            body.addView(playlistEditorAddButton)
        }
        playlistEditorContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(playlistEditorContent)
        renderPlaylistEditorContent()
    }

    private fun renderPlaylistEditorContent() {
        if (!::playlistEditorContent.isInitialized) return
        val playlist = playlists.firstOrNull { it.id == playlistEditorId } ?: return
        if (playlistEditorWideLayout && ::playlistEditorAvailableContent.isInitialized && ::playlistEditorPlaylistContent.isInitialized) {
            renderPlaylistEditorPane(playlistEditorAvailableContent, playlist, "available")
            renderPlaylistEditorPane(playlistEditorPlaylistContent, playlist, "playlist")
        } else {
            renderPlaylistEditorPane(playlistEditorContent, playlist, playlistEditorPane)
        }
    }

    private fun renderPlaylistEditorPane(target: LinearLayout, playlist: MusicPlaylist, pane: String) {
        target.removeAllViews()
        if (pane == "available") {
            val query = playlistEditorQuery.trim().lowercase(Locale.ROOT)
            val available = tracks.filter { track ->
                query.isBlank() || listOf(track.title, track.artist, track.album).any { it.lowercase(Locale.ROOT).contains(query) } || track.tags.any { it.lowercase(Locale.ROOT).contains(query) }
            }
            if (available.isEmpty()) target.addView(emptyState("No tracks match", "Try another title, artist, album or tag."))
            available.forEach { track ->
                val inPlaylist = track.id in playlist.trackIds
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(4.dp, 4.dp, 4.dp, 4.dp) }
                val checkbox = CheckBox(this).apply {
                    isChecked = track.id in selectedEditorTrackIds
                    isEnabled = !inPlaylist && !playlistEditorBusy
                    buttonTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
                    contentDescription = if (inPlaylist) "Already in ${playlist.name}" else "Select ${track.title}"
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedEditorTrackIds.add(track.id) else selectedEditorTrackIds.remove(track.id)
                        if (::playlistEditorAddButton.isInitialized) {
                            playlistEditorAddButton.text = "Add ${selectedEditorTrackIds.size} selected"
                            playlistEditorAddButton.isEnabled = selectedEditorTrackIds.isNotEmpty() && !playlistEditorBusy
                        }
                    }
                }
                row.addView(checkbox)
                val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                text.addView(AndroidUi.label(this, track.title, 14f, bold = true))
                text.addView(AndroidUi.label(this, "${track.artist.ifBlank { "Unknown artist" }} · ${if (inPlaylist) "Already in playlist" else AndroidUi.duration(track.durationSeconds)}", 12f, AndroidUi.SECONDARY_TEXT))
                row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(playlistPreviewAction(track))
                target.addView(row)
                target.addView(AndroidUi.divider(this))
            }
            return
        }

        if (playlist.trackIds.isEmpty()) {
            target.addView(emptyState("This playlist is empty", "Choose tracks in Available, then add your selection."))
            return
        }
        playlist.trackIds.forEachIndexed { index, id ->
            val track = tracks.firstOrNull { it.id == id } ?: return@forEachIndexed
            val card = AndroidUi.card(this)
            card.addView(AndroidUi.label(this, track.title, 14f, bold = true))
            card.addView(AndroidUi.label(this, track.artist, 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 2.dp, 0, 7.dp) })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(AndroidUi.action(this, "Up") { movePlaylistTrack(playlist, index, -1) }.apply { isEnabled = index > 0 }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(AndroidUi.action(this, "Down") { movePlaylistTrack(playlist, index, 1) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5.dp }; isEnabled = index < playlist.trackIds.lastIndex })
            actions.addView(playlistPreviewAction(track).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5.dp } })
            actions.addView(AndroidUi.action(this, "Remove") { removePlaylistTrack(playlist, id) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 5.dp } })
            card.addView(actions)
            target.addView(card)
        }
    }

    private fun isWidePlaylistEditorLayout(): Boolean =
        resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
            resources.configuration.screenWidthDp >= 600

    private fun playlistPreviewAction(track: Track): TextView {
        val isCurrentPreview = PlaybackService.isPlaylistPreviewTrack(track.id)
        return AndroidUi.action(this, if (isCurrentPreview) "Stop preview" else "Preview") {
            if (isCurrentPreview) {
                if (PlaybackService.stopPlaylistPreview()) status.text = "Preview stopped. Your previous playback session was restored."
                else status.text = "The preview session is no longer available."
            } else {
                if (offlineMode && track.id !in verifiedOfflineTrackIds) {
                    status.text = "This track is not downloaded and cannot be previewed offline."
                    return@action
                }
                val item = PlaybackService.mediaItems(api, offlineStore, accountId, listOf(track)).single()
                if (PlaybackService.startPlaylistPreview(item)) status.text = "Previewing ${track.title}. Your queue will be restored afterward."
                else status.text = "The audio service is still connecting. Try previewing again."
            }
            if (activeDestination == "playlist_editor") renderDestination("playlist_editor")
        }.apply {
            contentDescription = if (isCurrentPreview) "Stop preview of ${track.title}" else "Preview ${track.title}"
        }
    }

    private fun addSelectedToPlaylist(playlist: MusicPlaylist) {
        if (playlistEditorBusy) return
        val ids = tracks.map { it.id }.filter { it in selectedEditorTrackIds && it !in playlist.trackIds }
        if (ids.isEmpty()) { status.text = "Select tracks that are not already in this playlist."; return }
        playlistEditorBusy = true
        if (::playlistEditorAddButton.isInitialized) playlistEditorAddButton.isEnabled = false
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { api.addTracksToPlaylist(playlist.id, ids) }
                updatePlaylist(playlist.id) { it.copy(trackIds = (it.trackIds + ids).distinct()) }
                selectedEditorTrackIds.clear()
                status.text = "Added ${CountLabels.tracks(ids.size)} to ${playlist.name}."
                playlistEditorBusy = false
                renderPlaylistEditorContent()
                renderDestination("playlist_editor")
            } catch (error: Exception) {
                playlistEditorBusy = false
                if (::playlistEditorAddButton.isInitialized) playlistEditorAddButton.isEnabled = selectedEditorTrackIds.isNotEmpty()
                status.text = ConnectionErrors.message(error, "Could not add tracks.")
                renderPlaylistEditorContent()
            }
        }
    }

    private fun movePlaylistTrack(playlist: MusicPlaylist, index: Int, delta: Int) {
        if (playlistEditorBusy) return
        val order = PlaylistOrderPolicy.move(playlist.trackIds, index, delta) ?: return
        playlistEditorBusy = true
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { api.reorderManualPlaylist(playlist.id, order) }
                updatePlaylist(playlist.id) { it.copy(trackIds = order) }
                playlistEditorBusy = false
                renderPlaylistEditorContent()
                renderDestination("playlist_editor")
            } catch (error: Exception) { playlistEditorBusy = false; status.text = ConnectionErrors.message(error, "Could not reorder playlist."); renderPlaylistEditorContent() }
        }
    }

    private fun removePlaylistTrack(playlist: MusicPlaylist, trackId: String) {
        if (playlistEditorBusy) return
        playlistEditorBusy = true
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { api.removeTracksFromPlaylist(playlist.id, listOf(trackId)) }
                updatePlaylist(playlist.id) { it.copy(trackIds = it.trackIds.filterNot { id -> id == trackId }) }
                playlistEditorBusy = false
                renderPlaylistEditorContent()
                renderDestination("playlist_editor")
            } catch (error: Exception) { playlistEditorBusy = false; status.text = ConnectionErrors.message(error, "Could not remove track from playlist."); renderPlaylistEditorContent() }
        }
    }

    private fun promptRenamePlaylist(playlist: MusicPlaylist) {
        val input = EditText(this).apply { hint = "Playlist name"; setSingleLine(); setText(playlist.name); setTextColor(AndroidUi.PRIMARY_TEXT) }
        AlertDialog.Builder(this).setTitle("Rename playlist").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) { status.text = "Enter a playlist name."; return@setPositiveButton }
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { api.renameManualPlaylist(playlist.id, name) }
                        updatePlaylist(playlist.id) { it.copy(name = name) }
                        renderDestination("playlist_editor")
                    } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Could not rename playlist.") }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun updatePlaylist(id: String, update: (MusicPlaylist) -> MusicPlaylist) {
        playlists = playlists.map { if (it.id == id) update(it) else it }
    }

    private fun renderDownloads(body: LinearLayout) {
        val card = AndroidUi.card(this)
        card.addView(AndroidUi.label(this, "Device storage", 17f, bold = true))
        if (!offlineAvailabilityReady) {
            card.addView(AndroidUi.label(this, "Checking verified offline files…", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 5.dp, 0, 0) })
            refreshOfflineAvailability()
        } else {
            val downloaded = tracks.filter { it.id in verifiedOfflineTrackIds }
            val uniqueBytes = downloaded.distinctBy { it.contentSha256 }.sumOf { it.byteSize }
            card.addView(AndroidUi.label(
                this,
                DownloadsStoragePresentation.deviceSummary(
                    downloadedTrackCount = downloaded.size,
                    uniqueAudioFileCount = downloaded.distinctBy { it.contentSha256 }.size,
                    uniqueAudioBytes = uniqueBytes,
                    appAvailableBytes = filesDir.usableSpace,
                ),
                13f,
                AndroidUi.SECONDARY_TEXT,
            ).apply { setPadding(0, 5.dp, 0, 10.dp) })
            card.addView(AndroidUi.action(this, "Refresh offline library") { refreshLibraryInBackground() })
        }
        body.addView(card)

        val allDownloaded = offlineAvailabilityReady && tracks.all { it.id in verifiedOfflineTrackIds }
        if (!offlineMode && accountId.isNotBlank() && tracks.isNotEmpty() && (bulkDownloadRunning || !allDownloaded)) {
            body.addView(AndroidUi.action(
                this,
                if (bulkDownloadRunning) "Stop after current track" else "Download all songs · ${tracks.size}",
                primary = true,
            ) {
                if (bulkDownloadRunning) {
                    bulkDownloadStopRequested = true
                    status.text = "Will stop after the current track finishes downloading."
                } else confirmDownloadAllTracks()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 8.dp
                }
            })
        }

        renderAccountStorageSummary(body)

        val wifi = CheckBox(this).apply {
            text = "Wi-Fi only for downloads and sync"
            setTextColor(AndroidUi.PRIMARY_TEXT)
            isChecked = offlineStore.wifiOnly()
            isEnabled = !offlineMode
            setOnCheckedChangeListener { _, checked ->
                offlineStore.setWifiOnly(checked)
                PlaylistSyncScheduler.refresh(applicationContext)
                status.text = if (checked) "Downloads and playlist sync now wait for Wi-Fi." else "Downloads and playlist sync may use mobile data."
                renderDestination("downloads")
            }
        }
        body.addView(wifi)
        if (!latestBackgroundSyncIssue.isNullOrBlank() || offlineStore.backgroundSyncFailureMessage(accountId) != null) {
            body.addView(emptyState("Sync needs attention", latestBackgroundSyncIssue ?: offlineStore.backgroundSyncFailureMessage(accountId).orEmpty()))
        }
        if (!offlineMode) {
            val selected = playlists.filter { offlineStore.isPlaylistSyncEnabled(accountId, it.id) }
            if (selected.isNotEmpty()) {
                addSectionTitle(body, "Offline collections", "${selected.size} selected")
                selected.forEach { playlist ->
                    val synced = playlist.trackIds.count { it in verifiedOfflineTrackIds }
                    body.addView(AndroidUi.card(this).apply {
                        addView(AndroidUi.label(this@MainActivity, playlist.name, 15f, bold = true))
                        addView(AndroidUi.label(this@MainActivity, "$synced / ${playlist.trackIds.distinct().size} verified tracks", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 3.dp, 0, 8.dp) })
                        addView(AndroidUi.action(this@MainActivity, "Sync now") { lifecycleScope.launch { syncSelectedPlaylists() } })
                        addView(AndroidUi.action(this@MainActivity, "Stop keeping offline") { confirmStopKeepingPlaylistOffline(playlist) }.apply {
                            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6.dp }
                        })
                    }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8.dp } })
                }
            }
        }
        addSectionTitle(body, "Downloaded tracks", if (offlineAvailabilityReady) "Only verified files are shown" else "Verifying files")
        if (!offlineAvailabilityReady) return
        val downloaded = tracks.filter { it.id in verifiedOfflineTrackIds }
        selectedDownloadedTrackIds.retainAll(downloaded.mapTo(mutableSetOf()) { it.id })
        if (downloaded.isEmpty()) {
            selectedDownloadedTrackIds.clear()
            body.addView(emptyState("No music downloaded yet", "Download a track or keep a playlist offline to listen without a connection."))
            return
        }

        val search = EditText(this).apply {
            hint = "Search downloaded tracks"
            setSingleLine()
            setTextColor(AndroidUi.PRIMARY_TEXT)
            setHintTextColor(AndroidUi.SECONDARY_TEXT)
            setText(downloadedSearchQuery)
            contentDescription = "Search downloaded music"
        }
        body.addView(search)
        val matchingTracks = { DownloadedTrackSelectionPolicy.matching(downloaded, downloadedSearchQuery) }
        val selectionCount = AndroidUi.label(this, "", 13f, AndroidUi.ACCENT, bold = true).apply { setPadding(2.dp, 7.dp, 2.dp, 4.dp) }
        body.addView(selectionCount)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val removeSelected = AndroidUi.action(this, "Remove selected downloads") { confirmRemoveSelectedDownloads() }
        val selectionActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val selectMatching = AndroidUi.action(this, "Select all matching") {
            selectedDownloadedTrackIds.addAll(DownloadedTrackSelectionPolicy.selectMatching(selectedDownloadedTrackIds, matchingTracks()))
            updateDownloadedSelectionPresentation(selectionCount, removeSelected, downloaded, matchingTracks, rows)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        val deselect = AndroidUi.action(this, "Deselect") {
            selectedDownloadedTrackIds.clear()
            updateDownloadedSelectionPresentation(selectionCount, removeSelected, downloaded, matchingTracks, rows)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp } }
        selectionActions.addView(selectMatching)
        selectionActions.addView(deselect)
        body.addView(selectionActions)
        body.addView(removeSelected.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6.dp; bottomMargin = 6.dp } })
        body.addView(rows)

        fun refreshRowsAndSelection() = updateDownloadedSelectionPresentation(selectionCount, removeSelected, downloaded, matchingTracks, rows)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                downloadedSearchQuery = s?.toString().orEmpty()
                refreshRowsAndSelection()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        refreshRowsAndSelection()
    }

    private fun updateDownloadedSelectionPresentation(
        summary: TextView,
        removeButton: TextView,
        downloaded: List<Track>,
        matchingTracks: () -> List<Track>,
        rows: LinearLayout,
    ) {
        val visible = matchingTracks()
        val hiddenSelected = selectedDownloadedTrackIds.count { id -> downloaded.none { it.id == id } || visible.none { it.id == id } }
        summary.text = "${CountLabels.of(selectedDownloadedTrackIds.size, "selected track")} · ${CountLabels.of(visible.size, "shown", "shown")}" +
            if (hiddenSelected > 0) " · ${CountLabels.of(hiddenSelected, "selected track")} hidden by search" else ""
        summary.contentDescription = summary.text
        removeButton.text = if (bulkDownloadRemovalRunning) "Removing downloads…" else "Remove selected downloads · ${selectedDownloadedTrackIds.size}"
        removeButton.isEnabled = selectedDownloadedTrackIds.isNotEmpty() && !bulkDownloadRemovalRunning
        removeButton.alpha = if (removeButton.isEnabled) 1f else 0.55f
        rows.removeAllViews()
        visible.forEach { track ->
            rows.addView(downloadedTrackRow(track, track.id in selectedDownloadedTrackIds, downloaded) { checked ->
                val updated = if (checked) selectedDownloadedTrackIds + track.id else selectedDownloadedTrackIds - track.id
                selectedDownloadedTrackIds.clear()
                selectedDownloadedTrackIds.addAll(updated)
                refreshDownloadedRowsAfterSelection(summary, removeButton, downloaded, matchingTracks, rows)
            })
        }
    }

    private fun refreshDownloadedRowsAfterSelection(
        summary: TextView,
        removeButton: TextView,
        downloaded: List<Track>,
        matchingTracks: () -> List<Track>,
        rows: LinearLayout,
    ) = updateDownloadedSelectionPresentation(summary, removeButton, downloaded, matchingTracks, rows)

    private fun downloadedTrackRow(track: Track, selected: Boolean, downloaded: List<Track>, onSelected: (Boolean) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 56.dp
            setPadding(0, 4.dp, 0, 4.dp)
            background = if (selected) AndroidUi.rowBackground(this@MainActivity, AndroidUi.ACTIVE) else AndroidUi.rowBackground(this@MainActivity)
            contentDescription = "Downloaded track ${track.title} by ${track.artist}"
        }
        row.addView(CheckBox(this).apply {
            isChecked = selected
            buttonTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
            contentDescription = if (selected) "Deselect downloaded ${track.title}" else "Select downloaded ${track.title}"
            setOnCheckedChangeListener { _, checked -> onSelected(checked) }
        })
        val playing = controller?.currentMediaItem?.mediaId == track.id
        row.addView(trackArtwork(track.id, playing))
        row.addView(AndroidUi.trackIdentity(this, track.title, AndroidUi.trackMeta(track.artist, track.durationSeconds), playing).apply {
            minimumHeight = 48.dp
            isClickable = true
            isFocusable = true
            contentDescription = "Play ${track.title} by ${track.artist}"
            setOnClickListener { playTracks(downloaded, track.id, "Downloaded music") }
            setOnLongClickListener { onSelected(!selected); true }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(AndroidUi.iconAction(this, R.drawable.ic_more, "More actions for ${track.title}") { showDownloadedTrackActions(track, downloaded) })
        row.layoutParams = matchWrap()
        return row
    }

    private fun showDownloadedTrackActions(track: Track, downloaded: List<Track>) {
        val actions = mutableListOf("Play now")
        if (offlineStore.isManuallyDownloaded(accountId, track.id)) actions += "Remove direct download"
        if (playlists.any { playlist -> offlineStore.isPlaylistSyncEnabled(accountId, playlist.id) && track.id in playlist.trackIds }) actions += "View kept offline collection"
        AlertDialog.Builder(this).setTitle(track.title.ifBlank { "Untitled track" }).setItems(actions.toTypedArray()) { _, index ->
            when (actions[index]) {
                "Play now" -> playTracks(downloaded, track.id, "Downloaded music")
                "Remove direct download" -> {
                    selectedDownloadedTrackIds.clear()
                    selectedDownloadedTrackIds.add(track.id)
                    confirmRemoveSelectedDownloads()
                }
                "View kept offline collection" -> status.text = "This track is retained by an offline collection. Stop keeping that playlist offline below."
            }
        }.setNegativeButton("Cancel", null).show()
    }

    private fun confirmRemoveSelectedDownloads() {
        if (bulkDownloadRemovalRunning || accountId.isBlank() || selectedDownloadedTrackIds.isEmpty()) return
        val owner = accountId
        val selected = selectedDownloadedTrackIds.toSet()
        bulkDownloadRemovalRunning = true
        if (activeDestination == "downloads") renderDestination("downloads")
        lifecycleScope.launch {
            try {
                val preview = withContext(Dispatchers.IO) { offlineStore.previewManualDownloadRemoval(owner, selected) }
                if (owner != accountId) return@launch
                if (preview.directDownloadTrackCount == 0) {
                    status.text = if (preview.offlineCollectionTrackCount > 0) {
                        "These tracks are kept by offline collections. Stop keeping those playlists offline below to remove their local copies."
                    } else "The selected tracks no longer have direct downloads to remove."
                    return@launch
                }
                val retainedMessage = buildList {
                    if (preview.retainedUniqueAudioFiles > 0) add("${CountLabels.of(preview.retainedUniqueAudioFiles, "unique audio file")} · ${AndroidUi.bytes(preview.retainedUniqueBytes)} remain because other local references still use them")
                    if (preview.offlineCollectionTrackCount > 0) add("${CountLabels.of(preview.offlineCollectionTrackCount, "selected track")} are also kept by offline collections; those synced copies will stay")
                }.joinToString("\n")
                val detail = buildList {
                    add("${CountLabels.of(preview.directDownloadTrackCount, "direct download")} selected")
                    add("Estimated space freed: ${AndroidUi.bytes(preview.reclaimableUniqueBytes)}")
                    if (retainedMessage.isNotBlank()) add(retainedMessage)
                    add("Only this device is affected. Server music and other offline references stay safe.")
                }.joinToString("\n\n")
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Remove selected downloads?")
                    .setMessage(detail)
                    .setPositiveButton("Remove from device") { _, _ ->
                        lifecycleScope.launch {
                            val removed = withContext(Dispatchers.IO) { offlineStore.removeManualDownloads(owner, selected) }
                            if (owner != accountId) return@launch
                            selectedDownloadedTrackIds.removeAll(selected)
                            bulkDownloadRemovalRunning = false
                            offlineAvailabilityReady = false
                            status.text = "Removed ${CountLabels.tracks(removed)} from this device. Server music was not changed."
                            refreshOfflineAvailability(force = true)
                            if (appShellVisible && activeDestination == "downloads") renderDestination("downloads")
                        }
                    }
                    .setNegativeButton("Cancel") { _, _ ->
                        bulkDownloadRemovalRunning = false
                        if (appShellVisible && activeDestination == "downloads") renderDestination("downloads")
                    }
                    .setOnCancelListener {
                        bulkDownloadRemovalRunning = false
                        if (appShellVisible && activeDestination == "downloads") renderDestination("downloads")
                    }
                    .show()
            } catch (error: Exception) {
                bulkDownloadRemovalRunning = false
                status.text = ConnectionErrors.message(error, "Could not inspect local download references.")
                if (appShellVisible && activeDestination == "downloads") renderDestination("downloads")
            }
        }
    }

    private fun confirmStopKeepingPlaylistOffline(playlist: MusicPlaylist) {
        if (!offlineStore.isPlaylistSyncEnabled(accountId, playlist.id)) return
        val owner = accountId
        AlertDialog.Builder(this)
            .setTitle("Stop keeping ${playlist.name} offline?")
            .setMessage("The playlist and server music stay unchanged. Its local sync references are removed; tracks used by another offline collection or direct download remain on this device. You can keep it offline again later.")
            .setPositiveButton("Stop keeping offline") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { offlineStore.setPlaylistSync(owner, playlist, false) }
                    if (owner != accountId) return@launch
                    PlaylistSyncScheduler.refresh(applicationContext)
                    offlineAvailabilityReady = false
                    status.text = "Stopped keeping ${playlist.name} offline on this device."
                    refreshOfflineAvailability(force = true)
                    if (appShellVisible && activeDestination == "downloads") renderDestination("downloads")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renderAccountStorageSummary(body: LinearLayout) {
        addSectionTitle(body, "Account server storage", "Unique audio attributed to this account")
        val storage = storageUsage?.takeIf { storageUsageAccountId == accountId && storageUsageServerUrl == api.serverUrl() }
        when {
            storage != null -> body.addView(AndroidUi.card(this).apply {
                addView(AndroidUi.label(this@MainActivity, StorageUsagePresentation.summary(storage), 14f, bold = true))
                addView(AndroidUi.label(this@MainActivity, "This is server quota usage. Device free space is shown separately above.", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 0) })
                if (offlineMode) addView(AndroidUi.label(this@MainActivity, "Last available while connected; may be stale.", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 0) })
            })
            offlineMode -> body.addView(emptyState("Server storage unavailable offline", "Reconnect to refresh your account's attributed server usage."))
            storageUsageError != null -> {
                body.addView(emptyState("Server storage unavailable", storageUsageError.orEmpty()))
                body.addView(AndroidUi.action(this, "Retry server storage") { loadStorageUsage(force = true) })
            }
            else -> {
                body.addView(emptyState("Account server storage", if (storageUsageLoadingFor == accountId) "Loading your attributed server usage…" else "Account storage usage is available while connected to your server."))
                if (storageUsageLoadingFor != accountId) loadStorageUsage()
            }
        }
    }

    private fun renderAccount(body: LinearLayout) {
        body.addView(AndroidUi.card(this).apply {
            addView(AndroidUi.label(this@MainActivity, "Account & connection", 17f, bold = true))
            addView(AndroidUi.label(this@MainActivity, "Account ${accountId.ifBlank { "not signed in" }}", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 4.dp) })
            addView(AndroidUi.label(this@MainActivity, api.serverUrl(), 12f, AndroidUi.SECONDARY_TEXT))
            addView(AndroidUi.action(this@MainActivity, "Reconnect") { reconnect() }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10.dp }
            })
            addView(AndroidUi.action(this@MainActivity, "Sign out and revoke this device") { signOut() }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp }
            })
        })
        addSectionTitle(body, "Home", "Quick access, sections and automatic collections")
        body.addView(AndroidUi.action(this, "Customize Home") { showDestination("customize_home") })
        addSectionTitle(body, "Server storage", "Unique audio contributed by your imports")
        val storage = storageUsage?.takeIf { storageUsageAccountId == accountId && storageUsageServerUrl == api.serverUrl() }
        when {
            offlineMode -> body.addView(emptyState("Storage usage unavailable offline", "Reconnect to view your account's server storage."))
            storage != null -> body.addView(AndroidUi.card(this).apply {
                addView(AndroidUi.label(this@MainActivity, StorageUsagePresentation.summary(storage), 14f, bold = true))
                addView(AndroidUi.label(this@MainActivity, "Existing shared or identical audio does not use additional quota.", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 0) })
            })
            storageUsageError != null -> {
                body.addView(emptyState("Storage usage unavailable", storageUsageError.orEmpty()))
                body.addView(AndroidUi.action(this, "Retry storage usage") { loadStorageUsage(force = true) })
            }
            else -> {
                body.addView(emptyState("Account storage", if (storageUsageLoadingFor == accountId) "Loading your storage usage…" else "Storage usage is available while connected to your server."))
                if (storageUsageLoadingFor != accountId) loadStorageUsage()
            }
        }
        addSectionTitle(body, "Intelligent shuffle", "Saved on this device")
        val settings = AndroidUi.card(this)
        listOf(
            "Avoid consecutive artists when possible" to Pair(offlineStore::avoidSameArtistOnShuffle, offlineStore::setAvoidSameArtistOnShuffle),
            "Favor favorite tracks" to Pair(offlineStore::favorFavoritesOnShuffle, offlineStore::setFavorFavoritesOnShuffle),
            "Discover less-played tracks" to Pair(offlineStore::discoverLessPlayedOnShuffle, offlineStore::setDiscoverLessPlayedOnShuffle),
            "Down-rank frequently skipped tracks" to Pair(offlineStore::downRankSkippedOnShuffle, offlineStore::setDownRankSkippedOnShuffle),
        ).forEach { (label, preference) ->
            settings.addView(CheckBox(this).apply {
                text = label; setTextColor(AndroidUi.PRIMARY_TEXT); isChecked = preference.first()
                setOnCheckedChangeListener { _, checked -> preference.second(checked) }
            })
        }
        settings.addView(AndroidUi.action(this, "Smart shuffle visible library") { showSmartShuffle() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6.dp }
        })
        body.addView(settings)
        body.addView(AndroidUi.action(this, "Listening statistics") { showDestination("statistics") }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10.dp }
        })
        body.addView(AndroidUi.action(this, "Equalizer & audio") { openAudioSettings() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp }
        })
    }

    private fun loadStorageUsage(force: Boolean = false) {
        if (offlineMode || accountId.isBlank()) return
        if (!force && storageUsage != null && storageUsageAccountId == accountId && storageUsageServerUrl == api.serverUrl()) return
        if (storageUsageLoadingFor == accountId) return
        val owner = accountId
        val server = api.serverUrl()
        val generation = ++storageUsageGeneration
        storageUsageLoadingFor = owner
        storageUsageError = null
        if (appShellVisible && activeDestination in setOf("account", "downloads")) renderDestination(activeDestination)
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { api.loadStorageUsage() }
                if (generation != storageUsageGeneration || owner != accountId || server != api.serverUrl()) return@launch
                storageUsage = data
                storageUsageAccountId = owner
                storageUsageServerUrl = server
                storageUsageError = null
            } catch (error: Exception) {
                if (generation == storageUsageGeneration && owner == accountId && server == api.serverUrl()) storageUsageError = ConnectionErrors.message(error, "Could not load storage usage.")
            } finally {
                if (generation == storageUsageGeneration) storageUsageLoadingFor = null
                if (generation == storageUsageGeneration && appShellVisible && activeDestination in setOf("account", "downloads") && owner == accountId) renderDestination(activeDestination)
            }
        }
    }

    private fun renderStatistics(body: LinearLayout) {
        val data = statistics
        if (data == null) {
            if (offlineMode) {
                body.addView(emptyState("Statistics unavailable offline", "Reconnect to your server to load listening statistics."))
                return
            }
            val detail = when {
                statisticsError != null -> statisticsError.orEmpty()
                statisticsLoadingFor == accountId -> "Loading account listening history…"
                else -> "Statistics are available while connected to your server."
            }
            body.addView(emptyState(if (statisticsError == null) "Listening statistics" else "Statistics unavailable", detail))
            if (statisticsError != null) body.addView(AndroidUi.action(this, "Try again") { loadStatistics(force = true) })
            if (statisticsLoadingFor != accountId && statisticsError == null) loadStatistics()
            return
        }

        val overview = AndroidUi.card(this)
        overview.addView(AndroidUi.label(this, "Your listening", 18f, bold = true))
        val totalSongs = data.optInt("total_songs")
        val durationSummary = DurationSummary(
            totalKnownSeconds = data.optLong("total_duration_seconds"),
            knownTrackCount = data.optInt("duration_known_tracks"),
            unknownTrackCount = data.optInt("duration_unknown_tracks"),
        )
        val plays = data.optInt("total_plays")
        val favorites = data.optInt("favorite_songs")
        val hours = data.optLong("total_listening_ms") / 3_600_000.0
        overview.addView(AndroidUi.label(this, "${CountLabels.tracks(totalSongs)} · ${CountLabels.of(plays, "play")} · ${CountLabels.favorites(favorites)}", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 2.dp) })
        overview.addView(AndroidUi.label(this, "Library duration · ${durationSummary.label}", 13f, AndroidUi.SECONDARY_TEXT))
        overview.addView(AndroidUi.label(this, String.format(java.util.Locale.ROOT, "%.1f hours listened", hours), 13f, AndroidUi.ACCENT))
        body.addView(overview)

        val activity = AndroidUi.card(this)
        activity.addView(AndroidUi.label(this, "Recorded activity", 16f, bold = true))
        activity.addView(AndroidUi.label(this, "Account-authenticated listening events, grouped by period.", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 8.dp) })
        body.addView(activity)

        val periods = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        StatisticsPresentationModel.periods.forEach { period ->
            periods.addView(AndroidUi.action(this, StatisticsPresentationModel.periodLabel(period), primary = statisticsPeriod == period) {
                statisticsPeriod = period
                renderDestination("statistics")
            }.apply { layoutParams = weightedAction(4.dp); minHeight = 38.dp; setPadding(3.dp, 5.dp, 3.dp, 5.dp) })
        }
        body.addView(periods)
        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 5.dp, 0, 5.dp) }
        StatisticsPresentationModel.metrics.forEach { metric ->
            val label = when (metric) { "listened_ms" -> "Time"; "meaningful_plays" -> "Meaningful"; else -> "Starts" }
            metrics.addView(AndroidUi.action(this, label, primary = statisticsMetric == metric) {
                statisticsMetric = metric
                renderDestination("statistics")
            }.apply { layoutParams = weightedAction(4.dp); minHeight = 36.dp; setPadding(3.dp, 4.dp, 3.dp, 4.dp); contentDescription = StatisticsPresentationModel.metricLabel(metric) })
        }
        body.addView(metrics)
        renderRecordedActivity(body)
    }

    private fun renderRecordedActivity(parent: LinearLayout) {
        if (offlineMode) {
            parent.addView(emptyState("Recorded activity unavailable offline", "Connect to load server-synchronized listening events."))
            return
        }
        val current = statisticsActivity?.takeIf {
            it.optString("period") == statisticsPeriod && statisticsActivityAccountId == accountId && statisticsActivityServerUrl == api.serverUrl()
        }
        if (current == null) {
            val detail = when {
                statisticsActivityError != null -> statisticsActivityError.orEmpty()
                statisticsActivityLoadingFor == statisticsActivityKey() -> "Loading ${StatisticsPresentationModel.periodLabel(statisticsPeriod).lowercase()} activity…"
                else -> "Load recorded listening for ${StatisticsPresentationModel.periodLabel(statisticsPeriod).lowercase()}."
            }
            parent.addView(emptyState(if (statisticsActivityError == null) "Listening activity" else "Activity unavailable", detail))
            if (statisticsActivityError != null) parent.addView(AndroidUi.action(this, "Retry activity") { loadStatisticsActivity(force = true) })
            if (statisticsActivityLoadingFor != statisticsActivityKey() && statisticsActivityError == null) loadStatisticsActivity()
            return
        }

        val start = current.optString("start").takeUnless { it.isBlank() || it == "null" }
        val anchor = current.optString("anchor")
        val totals = current.optJSONObject("totals") ?: JSONObject()
        val periodCard = AndroidUi.card(this)
        periodCard.addView(AndroidUi.label(this, if (statisticsPeriod == "all") "All time through $anchor" else "${start ?: anchor} – $anchor", 13f, AndroidUi.SECONDARY_TEXT))
        periodCard.addView(AndroidUi.label(this, "${CountLabels.of(totals.optInt("sessions"), "session")} · ${CountLabels.of(totals.optInt("plays"), "start")} · ${CountLabels.of(totals.optInt("meaningful_plays"), "meaningful play")} · ${CountLabels.of(totals.optInt("skips"), "skip")}", 14f).apply { setPadding(0, 4.dp, 0, 3.dp) })
        periodCard.addView(AndroidUi.label(this, "${StatisticsPresentationModel.metricValue(totals.optLong("listened_ms"), "listened_ms")} listened", 14f, AndroidUi.ACCENT))
        periodCard.addView(AndroidUi.action(this, "Refresh listening activity") { loadStatisticsActivity(force = true) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6.dp } })
        parent.addView(periodCard)

        val periodUnit = if (statisticsPeriod == "30d") "per day" else "per month"
        val recentSuffix = if (statisticsPeriod == "all") " · recent 12 months" else ""
        val trendTitle = "${StatisticsPresentationModel.metricLabel(statisticsMetric)} $periodUnit$recentSuffix"
        renderActivityTrend(parent, trendTitle, current.optJSONArray("trend"), start.orEmpty(), anchor)
        val trackRanks = current.optJSONObject("top_tracks")?.optJSONArray(statisticsMetric)
        val artistRanks = current.optJSONObject("top_artists")?.optJSONArray(statisticsMetric)
        renderStatsRanking(parent, "Top tracks · ${StatisticsPresentationModel.metricLabel(statisticsMetric)}", trackRanks, "title", statisticsMetric, isArtist = false)
        renderStatsRanking(parent, "Top artists · ${StatisticsPresentationModel.metricLabel(statisticsMetric)}", artistRanks, "artist", statisticsMetric, isArtist = true)
    }

    private fun renderActivityTrend(parent: LinearLayout, title: String, rows: org.json.JSONArray?, periodStart: String, anchor: String) {
        addSectionTitle(parent, title)
        if (rows == null || rows.length() == 0) {
            parent.addView(emptyState("No recorded listening events", "Listening history will appear here after the server receives playback events."))
            return
        }
        val firstRow = (rows.length() - if (statisticsPeriod == "30d") 30 else 12).coerceAtLeast(0)
        val sourceRows = (firstRow until rows.length()).mapNotNull { index -> rows.optJSONObject(index) }.associateBy { it.optString("bucket") }
        val bucketSequence = StatisticsPresentationModel.bucketSequence(statisticsPeriod, periodStart, anchor)
        val buckets = if (bucketSequence.isNotEmpty()) {
            bucketSequence.map { bucket -> bucket to (sourceRows[bucket]?.optLong(statisticsMetric) ?: 0L).coerceAtLeast(0L) }
        } else {
            sourceRows.values.map { it.optString("bucket") to it.optLong(statisticsMetric).coerceAtLeast(0L) }
        }
        val maximum = buckets.maxOfOrNull { it.second } ?: 0L
        val chart = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, 4.dp, 0, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val chartHeight = 112.dp
        val maxBarHeight = 88.dp
        buckets.forEachIndexed { index, (bucket, value) ->
            val label = when {
                statisticsPeriod == "30d" && (index % 5 == 0 || index == buckets.lastIndex) -> bucket.takeLast(2)
                statisticsPeriod != "30d" -> bucket.takeLast(2)
                else -> ""
            }
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                contentDescription = "$bucket, ${StatisticsPresentationModel.metricValue(value, statisticsMetric)} ${StatisticsPresentationModel.metricLabel(statisticsMetric).lowercase()}"
                isFocusable = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }
            val barHeight = (maxBarHeight * StatisticsPresentationModel.barHeightPermille(value, maximum) / 1000).coerceAtLeast(if (value > 0) 3.dp else 2.dp)
            val bar = android.view.View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(AndroidUi.ACCENT)
                    cornerRadius = 3.dp.toFloat()
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight))
            val tick = AndroidUi.label(this, label, 8f, AndroidUi.SECONDARY_TEXT).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            column.addView(tick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 14.dp))
            chart.addView(column, LinearLayout.LayoutParams(0, chartHeight, 1f).apply {
                marginStart = 1.dp
                marginEnd = 1.dp
            })
        }
        parent.addView(chart)
        parent.addView(AndroidUi.label(this, "${StatisticsPresentationModel.metricLabel(statisticsMetric)} · dates use the displayed period", 11f, AndroidUi.SECONDARY_TEXT))
    }

    private fun renderStatsRanking(parent: LinearLayout, title: String, rows: org.json.JSONArray?, titleKey: String, metric: String, isArtist: Boolean) {
        addSectionTitle(parent, title)
        if (rows == null || rows.length() == 0) {
            parent.addView(emptyState("Nothing to rank yet", "Ranks use listening history recorded by your account."))
            return
        }
        for (index in 0 until minOf(rows.length(), 5)) {
            val row = rows.optJSONObject(index) ?: continue
            val name = row.optString(titleKey).ifBlank { "Unknown" }
            val amount = StatisticsPresentationModel.metricValue(row.optLong(metric), metric)
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            line.addView(AndroidUi.label(this, "${index + 1}. $name · $amount", 14f).apply {
                contentDescription = "${index + 1}, $name, $amount ${StatisticsPresentationModel.metricLabel(metric).lowercase()}"
                setPadding(8.dp, 6.dp, 8.dp, 6.dp)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!isArtist) {
                val trackId = row.optString("video_id")
                val track = tracks.firstOrNull { it.id == trackId }
                if (track != null) line.addView(AndroidUi.action(this, "Play") { playTracks(tracks, track.id, "Listening statistics") })
            }
            parent.addView(line)
        }
    }

    private fun loadStatistics(force: Boolean = false) {
        if (accountId.isBlank()) {
            statisticsError = "Sign in to load account statistics."
            renderDestination("statistics")
            return
        }
        if (!force && statistics != null && statisticsAccountId == accountId && statisticsServerUrl == api.serverUrl()) return
        if (statisticsLoadingFor == accountId) return
        val owner = accountId
        val server = api.serverUrl()
        val generation = ++statisticsRequestGeneration
        statisticsLoadingFor = owner
        statisticsError = null
        if (appShellVisible && activeDestination == "statistics") renderDestination("statistics")
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { api.loadStatistics() }
                if (generation != statisticsRequestGeneration || owner != accountId || server != api.serverUrl()) return@launch
                statistics = data
                statisticsAccountId = owner
                statisticsServerUrl = server
                statisticsError = null
            } catch (error: Exception) {
                if (generation == statisticsRequestGeneration && owner == accountId && server == api.serverUrl()) statisticsError = ConnectionErrors.message(error, "Could not load listening statistics.")
            } finally {
                if (generation == statisticsRequestGeneration) statisticsLoadingFor = null
                if (generation == statisticsRequestGeneration && appShellVisible && activeDestination == "statistics" && owner == accountId) renderDestination("statistics")
            }
        }
    }

    private fun statisticsActivityKey(owner: String = accountId, period: String = statisticsPeriod, server: String = api.serverUrl()): String = "$owner|$server|$period"

    private fun loadStatisticsActivity(force: Boolean = false) {
        if (offlineMode || accountId.isBlank()) return
        val owner = accountId
        val server = api.serverUrl()
        val period = statisticsPeriod
        val key = statisticsActivityKey(owner, period, server)
        if (!force && statisticsActivity?.optString("period") == period && statisticsActivityAccountId == owner && statisticsActivityServerUrl == server) return
        if (statisticsActivityLoadingFor == key) return
        val generation = ++statisticsActivityGeneration
        statisticsActivityLoadingFor = key
        statisticsActivityError = null
        if (appShellVisible && activeDestination == "statistics") renderDestination("statistics")
        lifecycleScope.launch {
            try {
                val activity = withContext(Dispatchers.IO) { api.loadStatisticsActivity(period) }
                if (generation != statisticsActivityGeneration || owner != accountId || server != api.serverUrl() || period != statisticsPeriod || offlineMode) return@launch
                statisticsActivity = activity
                statisticsActivityAccountId = owner
                statisticsActivityServerUrl = server
                statisticsActivityError = null
            } catch (error: Exception) {
                if (generation == statisticsActivityGeneration && owner == accountId && server == api.serverUrl() && period == statisticsPeriod && !offlineMode) {
                    statisticsActivityError = ConnectionErrors.message(error, "Could not load recorded listening activity.")
                }
            } finally {
                if (generation == statisticsActivityGeneration) {
                    statisticsActivityLoadingFor = null
                    if (appShellVisible && activeDestination == "statistics" && owner == accountId && server == api.serverUrl() && !offlineMode) renderDestination("statistics")
                }
            }
        }
    }

    private fun sectionTitle(title: String, subtitle: String = "") = AndroidUi.sectionHeader(this, title, subtitle)

    private fun addSectionTitle(parent: LinearLayout, title: String, subtitle: String = "") {
        parent.addView(sectionTitle(title, subtitle))
    }

    private fun emptyState(title: String, detail: String) = AndroidUi.card(this).apply {
        addView(AndroidUi.label(this@MainActivity, title, 15f, bold = true))
        addView(AndroidUi.label(this@MainActivity, detail, 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 4.dp, 0, 0) })
    }

    private fun trackRow(track: Track, showDownload: Boolean = true, onPlay: () -> Unit): LinearLayout {
        val selected = track.id in selectedTrackIds
        val selectionMode = selectedTrackIds.isNotEmpty()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 56.dp
            setPadding(0, 4.dp, 0, 4.dp)
            background = if (selected) AndroidUi.rowBackground(this@MainActivity, AndroidUi.ACTIVE) else AndroidUi.rowBackground(this@MainActivity)
            isFocusable = true
            contentDescription = if (selectionMode) "Select ${track.title} by ${track.artist}" else "Play ${track.title} by ${track.artist}"
            setOnClickListener { if (selectedTrackIds.isNotEmpty()) toggleTrackSelection(track.id) else onPlay() }
            setOnLongClickListener { toggleTrackSelection(track.id); true }
        }
        val playing = controller?.currentMediaItem?.mediaId == track.id
        val titleBlock = AndroidUi.trackIdentity(this, track.title, AndroidUi.trackMeta(track.artist, track.durationSeconds), playing).apply {
            minimumHeight = 48.dp
            isClickable = true; isFocusable = true
            contentDescription = if (selectionMode) "Select ${track.title} by ${track.artist}" else "Play ${track.title} by ${track.artist}"
            setOnClickListener { if (selectedTrackIds.isNotEmpty()) toggleTrackSelection(track.id) else onPlay() }
            setOnLongClickListener { toggleTrackSelection(track.id); true }
        }
        var swipeActionTriggered = false
        fun applySwipeAction(distanceX: Int, distanceY: Int): Boolean {
            if (swipeActionTriggered || offlineMode || activeDestination != "library" || selectedTrackIds.isNotEmpty()) return swipeActionTriggered
            val direction = LibrarySwipePolicy.direction(distanceX, distanceY, 72.dp) ?: return false
            swipeActionTriggered = true
            when (direction) {
                LibrarySwipeDirection.RIGHT -> setTrackFavorite(track, !track.favorite)
                LibrarySwipeDirection.LEFT -> confirmRemoveTrackFromLibrary(track)
            }
            return true
        }
        val swipeDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean {
                swipeActionTriggered = false
                return true
            }

            override fun onSingleTapUp(event: MotionEvent): Boolean {
                titleBlock.performClick()
                return true
            }

            override fun onLongPress(event: MotionEvent) { titleBlock.performLongClick() }

            override fun onScroll(start: MotionEvent?, current: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (start == null) return false
                val totalX = (current.x - start.x).toInt()
                val totalY = (current.y - start.y).toInt()
                return applySwipeAction(totalX, totalY)
            }

            override fun onFling(start: MotionEvent?, end: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val distanceX = (end.x - (start?.x ?: end.x)).toInt()
                val distanceY = (end.y - (start?.y ?: end.y)).toInt()
                return applySwipeAction(distanceX, distanceY)
            }
        })
        titleBlock.setOnTouchListener { view, event -> swipeDetector.onTouchEvent(event) }
        row.addView(trackArtwork(track.id, playing))
        row.addView(titleBlock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (selectionMode) {
            row.addView(CheckBox(this).apply {
                isChecked = selected
                buttonTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
                contentDescription = if (selected) "Deselect ${track.title}" else "Select ${track.title}"
                setOnCheckedChangeListener { _, _ -> toggleTrackSelection(track.id) }
            })
        } else {
            if (showDownload && track.id in verifiedOfflineTrackIds) {
                row.addView(View(this).apply {
                    contentDescription = "Downloaded for offline playback"
                    background = AndroidUi.icon(this@MainActivity, R.drawable.ic_download, AndroidUi.ACCENT)
                }, LinearLayout.LayoutParams(14.dp, 14.dp).apply { leftMargin = 6.dp })
            }
            if (!offlineMode) row.addView(AndroidUi.iconAction(this, R.drawable.ic_heart, if (track.favorite) "Remove ${track.title} from favorites" else "Add ${track.title} to favorites") {
                setTrackFavorite(track, !track.favorite)
            }.apply { setFavoriteIcon(this, track.favorite) })
            row.addView(AndroidUi.iconAction(this, R.drawable.ic_more, "More actions for ${track.title}") { showTrackActions(track, onPlay) })
        }
        row.layoutParams = matchWrap()
        return row
    }

    private fun showTrackActions(track: Track, onPlay: () -> Unit) {
        val actions = mutableListOf("Play now", "Play next", "Add to queue", "Track details")
        if (!offlineMode) {
            actions += if (track.favorite) "Remove from favorites" else "Add to favorites"
            actions += "Add to playlist"
            actions += "Edit personal tags"
            actions += if (offlineStore.isManuallyDownloaded(accountId, track.id)) "Remove offline copy" else "Download for offline"
            actions += "Remove from library"
        } else if (offlineStore.isManuallyDownloaded(accountId, track.id)) {
            actions += "Remove offline copy"
        }
        showContextActionSheet(track.title.ifBlank { "Untitled track" }, actions, track.artist.ifBlank { "Unknown artist" }) { index ->
            when (actions[index]) {
                "Play now" -> onPlay()
                "Play next" -> enqueueTrack(track, playNext = true)
                "Add to queue" -> enqueueTrack(track, playNext = false)
                "Track details" -> showTrackDetails(track)
                "Add to favorites" -> setTrackFavorite(track, true)
                "Remove from favorites" -> setTrackFavorite(track, false)
                "Add to playlist" -> showPlaylistPicker(track)
                "Edit personal tags" -> editTrackTags(track)
                "Download for offline", "Remove offline copy" -> downloadTrack(track)
                "Remove from library" -> confirmRemoveTrackFromLibrary(track)
            }
        }
    }

    private fun showContextActionSheet(title: String, actions: List<String>, subtitle: String = "", onAction: (Int) -> Unit) {
        val dialog = android.app.Dialog(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 16.dp, 16.dp, 10.dp)
            background = AndroidUi.rounded(AndroidUi.NAV_PANEL, 20.dp.toFloat())
        }
        content.addView(AndroidUi.label(this, title, 19f, bold = true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (subtitle.isNotBlank()) content.addView(AndroidUi.label(this, subtitle, 13f, AndroidUi.SECONDARY_TEXT).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, 3.dp, 0, 8.dp)
        })
        val actionList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            addView(actionList, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        actions.forEachIndexed { index, action ->
            actionList.addView(AndroidUi.action(this, action) {
                dialog.dismiss()
                onAction(index)
            }.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                minHeight = 48.dp
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 4.dp
                }
            })
        }
        val visibleActionRows = minOf(actions.size, 7)
        scroll.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            minOf(visibleActionRows * 52.dp, (resources.displayMetrics.heightPixels * 0.64f).toInt()),
        )
        content.addView(scroll)
        content.addView(AndroidUi.action(this, "Close") { dialog.dismiss() }.apply {
            minHeight = 48.dp
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 4.dp
            }
        })
        dialog.setContentView(content)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            attributes = attributes.apply { gravity = Gravity.BOTTOM; dimAmount = 0.46f }
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
        dialog.window?.apply {
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun enqueueTrack(track: Track, playNext: Boolean) = enqueueTracks(listOf(track), playNext)

    private fun enqueueTracks(tracksToAdd: List<Track>, playNext: Boolean) {
        val playable = tracksToAdd.filter { !offlineMode || it.id in verifiedOfflineTrackIds }
        if (playable.isEmpty()) { status.text = "No playable selected tracks are available."; return }
        val player = controller ?: run { status.text = "The playback service is still connecting."; return }
        val items = PlaybackService.mediaItems(api, offlineStore, accountId, playable)
        if (player.mediaItemCount == 0) {
            player.setMediaItems(items)
            player.prepare()
            if (playNext) player.play()
        } else {
            val index = PlaybackQueuePolicy.insertionIndex(player.mediaItemCount, player.currentMediaItemIndex, playNext)
            player.addMediaItems(index, items)
        }
        status.text = if (playNext) "${playable.size} selected track(s) will play next." else "Added ${playable.size} selected track(s) to the queue."
    }

    private fun showTrackDetails(track: Track) {
        val availability = if (track.id in verifiedOfflineTrackIds) "Downloaded and verified" else "Streaming available"
        val detail = listOf(
            "Artist: ${track.artist.ifBlank { "Unknown artist" }}",
            "Album: ${track.album.ifBlank { "Unknown album" }}",
            "Duration: ${formatDuration(track.durationSeconds)}",
            "Personal tags: ${track.tags.joinToString().ifBlank { "None" }}",
            "Availability: $availability",
            if (track.contentSha256.isBlank()) null else "Audio size: ${AndroidUi.bytes(track.byteSize)}",
        ).filterNotNull().joinToString("\n")
        AlertDialog.Builder(this).setTitle(track.title).setMessage(detail).setPositiveButton("Close", null).show()
    }

    private fun showPlaylistPicker(track: Track) {
        showPlaylistPicker(listOf(track))
    }

    private fun showPlaylistPicker(selectedTracks: List<Track>, initiallySelectedPlaylistIds: Set<String> = emptySet()) {
        if (offlineMode) {
            status.text = "Connect to the server to organize tracks into playlists."
            return
        }
        val targetTracks = selectedTracks.distinctBy { it.id }
        if (targetTracks.isEmpty()) return
        val owner = accountId
        val server = api.serverUrl()
        val selectedPlaylistIds = initiallySelectedPlaylistIds.toMutableSet()
        val dialog = android.app.Dialog(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 16.dp, 16.dp, 12.dp)
            background = AndroidUi.rounded(AndroidUi.NAV_PANEL, 20.dp.toFloat())
        }
        content.addView(AndroidUi.label(this, "Add ${CountLabels.of(targetTracks.size, "track")} to playlists", 19f, bold = true))
        content.addView(AndroidUi.label(this, "Choose one or more manual playlists. Existing memberships are kept.", 13f, AndroidUi.SECONDARY_TEXT).apply {
            setPadding(0, 4.dp, 0, 8.dp)
        })
        val search = EditText(this).apply {
            hint = "Search playlists"
            setSingleLine()
            setTextColor(AndroidUi.PRIMARY_TEXT)
            setHintTextColor(AndroidUi.SECONDARY_TEXT)
            setPadding(12.dp, 8.dp, 12.dp, 8.dp)
            background = AndroidUi.rounded(AndroidUi.CONTENT, 10.dp.toFloat())
            contentDescription = "Search writable playlists"
        }
        content.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = 8.dp
        })
        val selectionSummary = AndroidUi.label(this, "No playlists selected", 13f, AndroidUi.ACCENT, bold = true)
        content.addView(selectionSummary.apply { setPadding(2.dp, 2.dp, 2.dp, 8.dp) })
        val playlistRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rowsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            addView(playlistRows, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val listHeight = minOf(320.dp, (resources.displayMetrics.heightPixels * 0.42f).toInt())
        content.addView(rowsScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, listHeight))
        lateinit var renderPlaylistRows: () -> Unit
        lateinit var refreshPickerSummary: () -> Unit
        lateinit var applyPlaylistAssignments: () -> Unit
        val create = AndroidUi.action(this, "Create playlist") {
            val nameInput = EditText(this).apply {
                hint = "Playlist name"
                setSingleLine()
                setTextColor(AndroidUi.PRIMARY_TEXT)
                setHintTextColor(AndroidUi.SECONDARY_TEXT)
            }
            AlertDialog.Builder(this)
                .setTitle("Create manual playlist")
                .setView(nameInput)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create") { _, _ ->
                    val name = nameInput.text.toString().trim()
                    if (name.isBlank()) {
                        status.text = "Enter a playlist name."
                        return@setPositiveButton
                    }
                    lifecycleScope.launch {
                        try {
                            val id = withContext(Dispatchers.IO) { api.createManualPlaylist(name) }
                            if (owner != accountId || server != api.serverUrl()) return@launch
                            val created = MusicPlaylist(id, name, emptyList(), "manual")
                            playlists = (playlists.filterNot { it.id == id } + created).sortedBy { it.name.lowercase(Locale.ROOT) }
                            selectedPlaylistIds += id
                            status.text = "Created $name."
                            renderPlaylistRows()
                        } catch (error: Exception) {
                            status.text = ConnectionErrors.message(error, "Could not create playlist.")
                        }
                    }
                }
                .show()
        }
        content.addView(create, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 8.dp
        })
        lateinit var apply: TextView
        apply = AndroidUi.action(this, "Add to selected playlists", primary = true) { dialog.dismiss(); applyPlaylistAssignments() }
        content.addView(apply, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 6.dp
        })
        content.addView(AndroidUi.action(this, "Cancel") { dialog.dismiss() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 6.dp
        })

        renderPlaylistRows = {
            val manual = playlists.filter { it.kind == "manual" }.sortedBy { it.name.lowercase(Locale.ROOT) }
            val query = search.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val matches = manual.filter { query.isBlank() || it.name.lowercase(Locale.ROOT).contains(query) }
            playlistRows.removeAllViews()
            if (matches.isEmpty()) {
                playlistRows.addView(emptyState(if (manual.isEmpty()) "No manual playlists yet" else "No matching playlists", "Create a playlist here, then select it to organize these tracks."))
            }
            matches.forEach { playlist ->
                val alreadyPresent = targetTracks.count { track -> track.id in playlist.trackIds }
                val membership = when (alreadyPresent) {
                    0 -> "No tracks already present"
                    targetTracks.size -> "All selected tracks already present"
                    else -> "$alreadyPresent of ${targetTracks.size} already present"
                }
                playlistRows.addView(CheckBox(this).apply {
                    text = "${playlist.name}\n${CountLabels.of(playlist.trackIds.size, "track")} · $membership"
                    setTextColor(AndroidUi.PRIMARY_TEXT)
                    textSize = 14f
                    minHeight = 56.dp
                    isChecked = playlist.id in selectedPlaylistIds
                    contentDescription = "${playlist.name}, $membership"
                    buttonTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
                    setPadding(4.dp, 4.dp, 4.dp, 4.dp)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedPlaylistIds += playlist.id else selectedPlaylistIds -= playlist.id
                        refreshPickerSummary()
                    }
                })
            }
            refreshPickerSummary()
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderPlaylistRows()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        refreshPickerSummary = {
            val selectedCount = selectedPlaylistIds.size
            val existingMemberships = playlists.filter { it.id in selectedPlaylistIds }.sumOf { playlist -> targetTracks.count { it.id in playlist.trackIds } }
            selectionSummary.text = "${CountLabels.of(selectedCount, "playlist")} selected · ${CountLabels.of(targetTracks.size, "track")} · $existingMemberships existing memberships"
            apply.text = if (selectedCount == 0) "Select playlists to continue" else "Add to ${CountLabels.of(selectedCount, "playlist")}"
            apply.isEnabled = selectedCount > 0
        }
        applyPlaylistAssignments = assignment@{
            if (owner != accountId || server != api.serverUrl()) return@assignment
            val targets = playlists.filter { it.kind == "manual" && it.id in selectedPlaylistIds }
            if (targets.isEmpty()) return@assignment
            lifecycleScope.launch {
                var addedTrackCount = 0
                var updatedPlaylistCount = 0
                var existingMembershipCount = 0
                val failed = mutableListOf<MusicPlaylist>()
                for (playlist in targets) {
                    if (owner != accountId || server != api.serverUrl()) return@launch
                    val existingIds = playlist.trackIds.toSet()
                    val toAdd = targetTracks.map { it.id }.filterNot { it in existingIds }
                    existingMembershipCount += targetTracks.size - toAdd.size
                    if (toAdd.isEmpty()) continue
                    try {
                        withContext(Dispatchers.IO) { api.addTracksToPlaylist(playlist.id, toAdd) }
                        addedTrackCount += toAdd.size
                        updatedPlaylistCount += 1
                        playlists = playlists.map { current ->
                            if (current.id == playlist.id) current.copy(trackIds = (current.trackIds + toAdd).distinct()) else current
                        }
                    } catch (_: Exception) {
                        failed += playlist
                    }
                }
                status.text = buildString {
                    if (addedTrackCount == 0 && failed.isEmpty()) append("Everything is already in the selected playlists")
                    else append("Added ${CountLabels.of(addedTrackCount, "track")} to ${CountLabels.of(updatedPlaylistCount, "playlist")}")
                    if (existingMembershipCount > 0) append(" · skipped $existingMembershipCount existing memberships")
                    if (failed.isNotEmpty()) append(" · failed: ${failed.joinToString { it.name }}")
                    append(".")
                }
                if (activeDestination == "playlists" || activeDestination == "home") renderDestination(activeDestination)
                if (failed.isNotEmpty()) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Some playlists were not updated")
                        .setMessage("${failed.joinToString { it.name }} could not be updated. Successful playlists are saved; retry only the failed destinations.")
                        .setNegativeButton("Close", null)
                        .setPositiveButton("Retry failed") { _, _ -> showPlaylistPicker(targetTracks, failed.mapTo(linkedSetOf()) { it.id }) }
                        .show()
                }
            }
        }
        dialog.setContentView(content)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            attributes = attributes.apply { gravity = Gravity.BOTTOM; dimAmount = 0.46f }
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        renderPlaylistRows()
        dialog.show()
        dialog.window?.apply {
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun editTrackTags(track: Track) {
        val input = EditText(this).apply {
            hint = "One tag per line"
            setText(track.tags.joinToString("\n"))
            minLines = 3
            maxLines = 8
            setTextColor(AndroidUi.PRIMARY_TEXT)
            setHintTextColor(AndroidUi.SECONDARY_TEXT)
            setPadding(12.dp, 10.dp, 12.dp, 10.dp)
        }
        AlertDialog.Builder(this).setTitle("Personal tags").setMessage("Tags belong to your account.").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val tags = input.text.toString().lineSequence().map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase(Locale.ROOT) }.toList()
                lifecycleScope.launch {
                    try {
                        val saved = withContext(Dispatchers.IO) { api.setTrackTags(track.id, tags) }
                        replaceTrack(track.id) { it.copy(tags = saved) }
                        invalidateAccountDerivedData()
                        status.text = "Saved personal tags for ${track.title}."
                    } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Could not save personal tags.") }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun setTrackFavorite(track: Track, favorite: Boolean) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { api.setFavorite(track.id, favorite) }
                replaceTrack(track.id) { it.copy(favorite = favorite) }
                invalidateAccountDerivedData()
                status.text = if (favorite) "Added ${track.title} to favorites." else "Removed ${track.title} from favorites."
            } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Could not update favorites.") }
        }
    }

    private fun confirmRemoveTrackFromLibrary(track: Track) {
        if (offlineMode) {
            status.text = "Connect to the server to remove a track from your library."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Remove ${track.title} from your library?")
            .setMessage("This also removes it from your playlists and this device’s offline library. The server’s audio file is kept.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove from library") { _, _ -> removeTrackFromLibrary(track) }
            .show()
    }

    private fun removeTrackFromLibrary(track: Track) {
        if (!libraryRemovalInProgress.add(track.id)) return
        status.text = "Removing ${track.title} from your library…"
        lifecycleScope.launch {
            try {
                val removed = withContext(Dispatchers.IO) { api.removeTrackFromLibrary(track.id) }
                if (removed == 0) throw java.io.IOException("This track is no longer in your library. Refresh and try again.")
                tracks = tracks.filterNot { it.id == track.id }
                selectedTrackIds.remove(track.id)
                playlists = playlists.map { playlist -> playlist.copy(trackIds = playlist.trackIds.filterNot { it == track.id }) }
                homeCollectionTracks = homeCollectionTracks.filterNot { it.id == track.id }
                controller?.let { player ->
                    for (index in player.mediaItemCount - 1 downTo 0) {
                        if (player.getMediaItemAt(index).mediaId == track.id) player.removeMediaItem(index)
                    }
                }
                try {
                    val snapshot = withContext(Dispatchers.IO) { refreshLibraryAndSync() }
                    showLibrary(snapshot, offline = false)
                    status.text = "Removed ${track.title} from your library. The server audio file was kept."
                } catch (_: Exception) {
                    if (appShellVisible && activeDestination == "library") renderDestination("library")
                    status.text = "Removed ${track.title} from your library. The server audio file was kept; refresh to update offline copies."
                }
            } catch (error: Exception) {
                status.text = ConnectionErrors.message(error, "Could not remove ${track.title} from your library.")
            } finally {
                libraryRemovalInProgress.remove(track.id)
            }
        }
    }

    private fun replaceTrack(id: String, update: (Track) -> Track) {
        tracks = tracks.map { if (it.id == id) update(it) else it }
        selectedLibraryGroup = selectedLibraryGroup?.let { group -> group.copy(tracks = group.tracks.map { if (it.id == id) update(it) else it }) }
        homeCollectionTracks = homeCollectionTracks.map { if (it.id == id) update(it) else it }
        if (appShellVisible && activeDestination == "library") showTracks()
    }

    private fun invalidateAccountDerivedData() {
        storageUsageGeneration++
        storageUsage = null
        storageUsageAccountId = ""
        storageUsageServerUrl = ""
        storageUsageLoadingFor = null
        storageUsageError = null
        statisticsRequestGeneration++
        statisticsLoadingFor = null
        statistics = null
        statisticsAccountId = ""
        statisticsActivityGeneration++
        statisticsActivity = null
        statisticsActivityAccountId = ""
        statisticsActivityServerUrl = ""
        statisticsActivityLoadingFor = null
        statisticsActivityError = null
        homeRequestGeneration++
        homeLoadingFor = null
        homePreferencesAccountId = ""
        homeError = null
        if (!offlineMode && activeDestination == "home") loadHomeData(force = true)
        else if (activeDestination == "statistics") renderDestination("statistics")
        else if (activeDestination == "library") renderDestination("library")
    }

    private fun playTracks(rows: List<Track>, startId: String?, queueTitle: String) {
        val available = rows.filter { !offlineMode || it.id in verifiedOfflineTrackIds }
        if (available.isEmpty()) { status.text = "No playable tracks are available in this collection."; return }
        val start = startId?.let { id -> available.indexOfFirst { it.id == id }.coerceAtLeast(0) } ?: 0
        controller?.let { player ->
            player.setMediaItems(PlaybackService.mediaItems(api, offlineStore, accountId, available), start, 0L)
            player.prepare(); player.play(); status.text = "Playing from $queueTitle"
        } ?: run { status.text = "The playback service is still connecting. Try again." }
    }

    private fun smartShuffleVisible() {
        val candidates = visibleLibraryTracks().filter { !offlineMode || it.id in verifiedOfflineTrackIds }
        if (candidates.isEmpty()) { status.text = "No playable tracks are available to shuffle."; return }
        val shuffled = IntelligentShuffle.order(
            candidates,
            avoidSameArtist = offlineStore.avoidSameArtistOnShuffle(),
            favorFavorites = offlineStore.favorFavoritesOnShuffle(),
            discoverLessPlayed = offlineStore.discoverLessPlayedOnShuffle(),
            downRankSkipped = offlineStore.downRankSkippedOnShuffle(),
        )
        playTracks(shuffled, null, "Smart shuffle")
    }

    private fun togglePlaylistSync(playlist: MusicPlaylist) {
        val owner = accountId
        val pendingKey = "$owner:${playlist.id}"
        if (owner.isBlank() || pendingKey in pendingPlaylistSyncIds) return
        pendingPlaylistSyncIds += pendingKey
        renderDestination(activeDestination)
        lifecycleScope.launch {
            try {
                val enable = withContext(Dispatchers.IO) {
                    val shouldEnable = !offlineStore.isPlaylistSyncEnabled(owner, playlist.id)
                    offlineStore.setPlaylistSync(owner, playlist, shouldEnable)
                    shouldEnable
                }
                if (owner != accountId) return@launch
                PlaylistSyncScheduler.refresh(applicationContext)
                if (enable) syncSelectedPlaylists()
                else {
                    status.text = "Playlist removed from offline sync. Tracks still needed by other playlists stay on this device."
                    renderDestination(activeDestination)
                }
            } catch (error: Exception) {
                if (owner == accountId) status.text = ConnectionErrors.message(error, "Could not update offline playlist sync.")
            } finally {
                pendingPlaylistSyncIds -= pendingKey
                if (owner == accountId && appShellVisible) renderDestination(activeDestination)
            }
        }
    }

    private suspend fun syncSelectedPlaylists() {
        if (accountId.isBlank()) return
        status.text = "Syncing offline playlists…"
        try {
            val report = withContext(Dispatchers.IO) {
                offlineStore.syncSelectedPlaylists(api, accountId, LibrarySnapshot(accountId, tracks, playlists)) { title, done, total ->
                    runOnUiThread { status.text = if (total > 0) "Syncing $title · ${done * 100 / total}%" else "Syncing $title…" }
                }
            }
            latestBackgroundSyncIssue = report.failures.firstOrNull()
            offlineStore.setBackgroundSyncFailed(accountId, report.failures.isNotEmpty())
            status.text = syncStatus("Offline sync finished", report)
            offlineAvailabilityReady = false
            renderDestination("downloads")
            refreshOfflineAvailability(force = true)
        } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Offline sync failed.") }
    }

    private fun downloadTrack(track: Track) {
        if (offlineStore.isManuallyDownloaded(accountId, track.id)) {
            offlineStore.removeManualDownload(accountId, track.id)
            verifiedOfflineTrackIds.remove(track.id)
            status.text = "Removed ${track.title} from individual downloads. Playlist copies are kept when still needed."
            if (activeDestination == "library") showTracks() else renderDestination(activeDestination)
            return
        }
        if (offlineStore.wifiOnly() && !offlineStore.isOnWifi()) { status.text = "Downloads are set to Wi-Fi only. Connect to Wi-Fi or change the setting in Downloads."; return }
        status.text = "Downloading ${track.title}…"
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    offlineStore.download(api, accountId, track) { done, total ->
                        runOnUiThread { status.text = if (total > 0) "Downloading ${track.title} · ${done * 100 / total}%" else "Downloading ${track.title}…" }
                    }
                    runCatching { offlineStore.cacheArtwork(api, accountId, track) }
                }
                status.text = "Saved ${track.title} for offline playback."
                offlineAvailabilityReady = false
                refreshOfflineAvailability(force = true)
            } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Offline download failed.") }
        }
    }

    private fun confirmDownloadAllTracks() = confirmDownloadTracks(tracks.toList(), "library", wholeLibrary = true)

    private fun confirmDownloadTracks(targetTracks: List<Track>, targetLabel: String, wholeLibrary: Boolean = false) {
        if (offlineMode || accountId.isBlank()) {
            status.text = "Connect to your library before downloading music."
            return
        }
        if (bulkDownloadRunning || bulkDownloadPreflightRunning) return
        if (offlineStore.wifiOnly() && !offlineStore.isOnWifi()) {
            status.text = "Downloads are set to Wi-Fi only. Connect to Wi-Fi or change the setting in Downloads."
            return
        }
        val libraryTracks = targetTracks.distinctBy { it.id }
        if (libraryTracks.isEmpty()) {
            status.text = "There are no tracks in this view to download."
            return
        }
        val owner = accountId
        val server = api.serverUrl()
        bulkDownloadPreflightRunning = true
        status.text = "Checking downloaded files and device storage…"
        lifecycleScope.launch {
            try {
                val verifiedIds = withContext(Dispatchers.IO) {
                    libraryTracks.filter { offlineStore.localFile(owner, it.id, it.contentSha256, it.byteSize) != null }
                        .mapTo(mutableSetOf()) { it.id }
                }
                if (owner != accountId || server != api.serverUrl()) return@launch
                val preflight = DownloadAllPreflightPolicy.calculate(libraryTracks, verifiedIds, filesDir.usableSpace)
                val wifiRule = if (offlineStore.wifiOnly()) "Wi-Fi only is on." else "Mobile data is allowed."
                val spaceWarning = if (preflight.additionalUniqueBytes > preflight.deviceFreeBytes) {
                    " The additional audio estimate is larger than currently free device space; some tracks may fail."
                } else ""
                val details = buildString {
                    append("Selected: ${CountLabels.tracks(preflight.selectedTracks)} · eligible: ${CountLabels.tracks(preflight.eligibleTracks)} · already verified: ${CountLabels.tracks(preflight.alreadyVerifiedTracks)}\n")
                    append("To download: ${CountLabels.tracks(preflight.tracksToDownload)} · additional unique audio: ${CountLabels.of(preflight.additionalUniqueFiles, "file")} · ${AndroidUi.bytes(preflight.additionalUniqueBytes)}\n")
                    append("Device free space: ${AndroidUi.bytes(preflight.deviceFreeBytes)} · skipped without verified manifest: ${CountLabels.tracks(preflight.skippedWithoutManifest)}\n")
                    append("$wifiRule You can stop after the current track.$spaceWarning")
                }
                val dialogTitle = when {
                    wholeLibrary -> "Download all library tracks?"
                    targetLabel == "selected tracks" -> "Download selected tracks?"
                    else -> "Download ${CountLabels.tracks(libraryTracks.size)} from $targetLabel?"
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(dialogTitle)
                    .setMessage(details)
                    .setNegativeButton("Cancel") { _, _ -> status.text = "Download cancelled." }
                    .setPositiveButton(if (wholeLibrary) "Download all" else "Download") { _, _ -> downloadAllTracks(libraryTracks, targetLabel) }
                    .show()
            } catch (error: Exception) {
                if (owner == accountId && server == api.serverUrl()) {
                    status.text = ConnectionErrors.message(error, "Could not check device downloads before starting.")
                }
            } finally {
                bulkDownloadPreflightRunning = false
            }
        }
    }

    private fun downloadAllTracks(targetTracks: List<Track>, targetLabel: String) {
        if (bulkDownloadRunning || offlineMode || accountId.isBlank()) return
        if (offlineStore.wifiOnly() && !offlineStore.isOnWifi()) {
            status.text = "Downloads are set to Wi-Fi only. Connect to Wi-Fi or change the setting in Downloads."
            return
        }
        val owner = accountId
        val server = api.serverUrl()
        val libraryTracks = targetTracks.distinctBy { it.id }
        bulkDownloadRunning = true
        bulkDownloadStopRequested = false
        if (appShellVisible && activeDestination in setOf("library", "downloads")) renderDestination(activeDestination)
        status.text = "Starting downloads for ${libraryTracks.size} library tracks…"
        lifecycleScope.launch {
            var saved = 0
            var alreadySaved = 0
            var skipped = 0
            var unavailable = 0
            var networkStopped = false
            val failures = mutableListOf<String>()
            try {
                libraryTracks.forEachIndexed { index, track ->
                    if (bulkDownloadStopRequested || networkStopped || owner != accountId || server != api.serverUrl()) return@forEachIndexed
                    if (offlineStore.wifiOnly() && !offlineStore.isOnWifi()) {
                        skipped += libraryTracks.size - index
                        networkStopped = true
                        status.text = "Stopped: Wi-Fi is required for the remaining downloads."
                        return@forEachIndexed
                    }
                    if (!track.contentSha256.matches(Regex("[a-fA-F0-9]{64}")) || track.byteSize <= 0) {
                        unavailable++
                        return@forEachIndexed
                    }
                    val alreadyVerified = withContext(Dispatchers.IO) {
                        offlineStore.isManuallyDownloaded(owner, track.id) &&
                            offlineStore.localFile(owner, track.id, track.contentSha256, track.byteSize) != null
                    }
                    if (alreadyVerified) {
                        alreadySaved++
                        saved++
                        return@forEachIndexed
                    }
                    status.text = "Downloading track ${index + 1} of ${libraryTracks.size} · ${track.title}…"
                    try {
                        withContext(Dispatchers.IO) {
                            offlineStore.download(api, owner, track) { done, total ->
                                runOnUiThread {
                                    if (bulkDownloadRunning) {
                                        status.text = if (total > 0) {
                                            "Downloading track ${index + 1} of ${libraryTracks.size} · ${track.title} · ${done * 100 / total}%"
                                        } else "Downloading track ${index + 1} of ${libraryTracks.size} · ${track.title}…"
                                    }
                                }
                            }
                        }
                        saved++
                    } catch (error: Exception) {
                        failures += "${track.title}: ${ConnectionErrors.message(error, "download failed")}"
                    }
                }
                when {
                    owner != accountId || server != api.serverUrl() -> status.text = "Stopped because the signed-in account or server changed."
                    bulkDownloadStopRequested -> status.text = "Stopped after the current track · saved ${CountLabels.tracks(saved)} of ${CountLabels.tracks(libraryTracks.size)}."
                    failures.isEmpty() && skipped == 0 && unavailable == 0 -> status.text = "Saved ${CountLabels.tracks(saved)} for offline playback."
                    else -> status.text = buildString {
                        append("Saved ${CountLabels.tracks(saved)} of ${CountLabels.tracks(libraryTracks.size)} in $targetLabel")
                        if (alreadySaved > 0) append(" · ${CountLabels.tracks(alreadySaved)} already verified")
                        if (skipped > 0) append(" · ${CountLabels.tracks(skipped)} deferred")
                        if (unavailable > 0) append(" · ${CountLabels.of(unavailable, "track")} skipped because the server has no verified audio manifest")
                        if (failures.isNotEmpty()) append(" · ${CountLabels.of(failures.size, "failed track")}: ${failures.first()}")
                    }
                }
            } finally {
                bulkDownloadRunning = false
                bulkDownloadStopRequested = false
                offlineAvailabilityReady = false
                refreshOfflineAvailability(force = true)
                if (owner == accountId && appShellVisible && activeDestination in setOf("library", "downloads")) renderDestination(activeDestination)
            }
        }
    }

    private fun refreshOfflineAvailability(force: Boolean = false) {
        if (accountId.isBlank() || !::offlineStore.isInitialized) return
        if (force) {
            offlineAvailabilityGeneration++
            offlineAvailabilityLoading = false
        }
        if (offlineAvailabilityLoading) return
        offlineAvailabilityLoading = true
        val generation = ++offlineAvailabilityGeneration
        val owner = accountId
        val snapshot = tracks
        lifecycleScope.launch {
            try {
                val ids = withContext(Dispatchers.IO) {
                    snapshot.filter { offlineStore.localFile(owner, it.id, it.contentSha256, it.byteSize) != null }.mapTo(mutableSetOf()) { it.id }
                }
                if (generation != offlineAvailabilityGeneration || owner != accountId) return@launch
                verifiedOfflineTrackIds = ids
                offlineAvailabilityReady = true
                if (appShellVisible && (activeDestination == "downloads" || activeDestination == "library")) renderDestination(activeDestination)
            } catch (error: Exception) {
                if (generation == offlineAvailabilityGeneration && owner == accountId) {
                    status.text = ConnectionErrors.message(error, "Could not verify downloaded files.")
                    offlineAvailabilityReady = true
                    verifiedOfflineTrackIds.clear()
                    if (appShellVisible && activeDestination == "downloads") renderDestination(activeDestination)
                }
            } finally {
                if (generation == offlineAvailabilityGeneration) offlineAvailabilityLoading = false
            }
        }
    }

    private fun refreshLibraryInBackground() {
        lifecycleScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) { refreshLibraryAndSync() }
                showLibrary(snapshot, offline = false)
                status.text = syncStatus("Library refreshed · ${CountLabels.tracks(snapshot.tracks.size)}", latestSyncReport)
            } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Could not refresh the library.") }
        }
    }

    private fun showQueue() {
        val player = controller ?: run { status.text = "The playback service is still connecting."; return }
        if (player.mediaItemCount == 0) { status.text = "The queue is empty."; return }
        showDestination("queue")
    }

    private fun renderNowPlaying(body: LinearLayout) {
        val player = controller
        val item = player?.currentMediaItem
        if (player == null || item == null) {
            body.addView(emptyState("Nothing is playing", "Choose a track from Home, Library or Playlists to open full playback controls."))
            body.addView(AndroidUi.action(this, "Browse Library", primary = true) { showDestination("library") })
            return
        }
        val track = tracks.firstOrNull { it.id == item.mediaId }
        val coverSize = minOf(resources.displayMetrics.widthPixels - 120.dp, resources.displayMetrics.heightPixels * 34 / 100)
        body.addView(View(this).apply {
            background = RecordDrawable(12.dp.toFloat())
            artwork.show(this, item.mediaId, coverSize, 12.dp.toFloat())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(coverSize, coverSize).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = 4.dp; bottomMargin = 16.dp })

        val identity = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nowPlayingTitle = AndroidUi.label(this, "", 20f, bold = true)
        nowPlayingArtist = AndroidUi.label(this, "", 14f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 2.dp, 0, 0) }
        nowPlayingState = AndroidUi.label(this, "", 12f, AndroidUi.ACCENT).apply { setPadding(0, 2.dp, 0, 0) }
        listOf(nowPlayingTitle, nowPlayingArtist, nowPlayingState).forEach(names::addView)
        identity.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (track != null && !offlineMode) identity.addView(AndroidUi.iconAction(this, R.drawable.ic_heart, if (track.favorite) "Remove from favorites" else "Add to favorites") {
            setTrackFavorite(track, !track.favorite)
        }.apply { setFavoriteIcon(this, track.favorite) })
        body.addView(identity, matchWrap())

        nowPlayingSeek = playerSlider("Track position").apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && ::nowPlayingTime.isInitialized) nowPlayingTime.text = currentTimeLabel(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    controller?.let { active -> if (active.duration > 0 && active.duration != C.TIME_UNSET) active.seekTo(active.duration * (seekBar?.progress ?: 0) / 1000L) }
                }
            })
        }
        body.addView(nowPlayingSeek, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40.dp).apply { topMargin = 8.dp })
        nowPlayingTime = AndroidUi.label(this, "0:00 / 0:00", 12f, AndroidUi.SECONDARY_TEXT)
        body.addView(nowPlayingTime)

        val transport = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, 4.dp, 0, 8.dp) }
        val spaced = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 6.dp; rightMargin = 6.dp } }
        transport.addView(AndroidUi.iconAction(this, R.drawable.ic_list, "Queue, ${CountLabels.tracks(player.mediaItemCount)}") { showQueue() }, spaced())
        transport.addView(AndroidUi.iconAction(this, R.drawable.ic_prev, "Previous track", AndroidUi.PRIMARY_TEXT) { controller?.seekToPreviousMediaItem() }, spaced())
        nowPlayingToggle = AndroidUi.iconAction(this, R.drawable.ic_play, "Play", AndroidUi.ON_ACCENT) {
            controller?.let { active -> if (active.isPlaying) active.pause() else active.play() }
        }.apply { background = AndroidUi.rounded(AndroidUi.ACCENT, 32.dp.toFloat()) }
        transport.addView(nowPlayingToggle, LinearLayout.LayoutParams(64.dp, 64.dp).apply { leftMargin = 6.dp; rightMargin = 6.dp })
        transport.addView(AndroidUi.iconAction(this, R.drawable.ic_next, "Next track", AndroidUi.PRIMARY_TEXT) { controller?.seekToNextMediaItem() }, spaced())
        nowPlayingRepeat = AndroidUi.iconAction(this, R.drawable.ic_repeat, repeatLabel(player.repeatMode)) { cycleRepeatMode() }
        transport.addView(nowPlayingRepeat, spaced())
        body.addView(transport, matchWrap())

        nowPlayingVolumeLabel = AndroidUi.withIcon(AndroidUi.label(this, "", 12f, AndroidUi.SECONDARY_TEXT), R.drawable.ic_volume)
        body.addView(nowPlayingVolumeLabel)
        nowPlayingVolume = playerSlider("Phone volume").apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                    updatePhoneVolume()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    updatePhoneVolume()
                }
            })
        }
        body.addView(nowPlayingVolume, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40.dp))

        val extras = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 8.dp, 0, 0) }
        extras.addView(AndroidUi.withIcon(AndroidUi.action(this, "Equalizer") { openAudioSettings() }, R.drawable.ic_audio).apply { contentDescription = "Equalizer & audio settings" })
        if (track != null && !offlineMode) extras.addView(AndroidUi.withIcon(AndroidUi.action(this, "Add to playlist") { showPlaylistPicker(track) }, R.drawable.ic_plus), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 8.dp })
        body.addView(extras)

        val upcoming = (player.currentMediaItemIndex + 1 until player.mediaItemCount).take(3)
        if (upcoming.isNotEmpty()) {
            addSectionTitle(body, "Up next")
            upcoming.forEach { index -> body.addView(queueRow(player, index)) }
        }
        updateNowPlaying(player)
    }

    private fun playerSlider(description: String) = SeekBar(this).apply {
        contentDescription = description
        progressTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(AndroidUi.SECONDARY_TEXT)
        thumbTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
        setPadding(10.dp, 0, 10.dp, 0)
    }

    private fun renderAudioSettings(body: LinearLayout) {
        body.addView(AndroidUi.action(this, if (audioSettingsReturnDestination == "account") "Back to Settings" else "Back to Now Playing") {
            showDestination(audioSettingsReturnDestination)
        })
        body.addView(AndroidUi.label(this, "Crossfade", 18f, bold = true).apply { setPadding(0, 10.dp, 0, 2.dp) })
        body.addView(AndroidUi.label(this, "Blend adjacent tracks on this device. Streaming and downloaded tracks use the same setting.", 13f, AndroidUi.SECONDARY_TEXT))
        val crossfadeValue = AndroidUi.label(this, CrossfadePolicy.label(CrossfadeSettingsStore.read(this)), 12f, AndroidUi.SECONDARY_TEXT)
        body.addView(crossfadeValue)
        body.addView(SeekBar(this).apply {
            max = CrossfadePolicy.MAX_DURATION_MS / CrossfadePolicy.STEP_MS
            progress = CrossfadeSettingsStore.read(this@MainActivity) / CrossfadePolicy.STEP_MS
            contentDescription = "Crossfade duration"
            progressTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
            thumbTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val durationMs = progress * CrossfadePolicy.STEP_MS
                        crossfadeValue.text = CrossfadePolicy.label(durationMs)
                        CrossfadeSettingsStore.write(this@MainActivity, durationMs)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    CrossfadeSettingsStore.write(this@MainActivity, (seekBar?.progress ?: progress) * CrossfadePolicy.STEP_MS)
                }
            })
        })
        body.addView(CheckBox(this).apply {
            text = "Normalize track loudness"
            contentDescription = "Normalize track loudness"
            setTextColor(AndroidUi.PRIMARY_TEXT)
            isChecked = LoudnessNormalizationSettingsStore.read(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                LoudnessNormalizationSettingsStore.write(this@MainActivity, checked)
                status.text = if (checked) "Track loudness normalization enabled for this device." else "Track loudness normalization disabled."
            }
        })
        body.addView(AndroidUi.label(this, "Balances quieter and louder tracks from decoded audio with a bounded gain. Disable it for untouched source levels.", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 0, 0, 10.dp) })
        body.addView(AndroidUi.label(this, "Equalizer", 18f, bold = true))
        body.addView(AndroidUi.label(this, "Five adjustable filters process streamed and downloaded audio before it reaches Android’s audio output.", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 5.dp, 0, 10.dp) })
        val saved = AudioSettingsStore.read(this)
        var currentLevels = EqualizerPolicy.sanitize(saved.levelsMillibels)
        body.addView(CheckBox(this).apply {
            text = "Enable equalizer"
            setTextColor(AndroidUi.PRIMARY_TEXT)
            isChecked = saved.enabled
            setOnCheckedChangeListener { _, checked ->
                AudioSettingsStore.write(this@MainActivity, EqualizerSettings(checked, currentLevels))
                status.text = if (checked) "Equalizer enabled for this device." else "Equalizer disabled."
            }
        })
        listOf("Flat", "Bass", "Vocal", "Treble").chunked(2).forEach { rowPresets ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowPresets.forEach { preset ->
                row.addView(AndroidUi.action(this, preset) {
                    currentLevels = EqualizerPolicy.presets.getValue(preset)
                    AudioSettingsStore.write(this, AudioSettingsStore.read(this).copy(levelsMillibels = currentLevels))
                    status.text = "$preset equalizer preset selected."
                    renderDestination("audio_settings")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6.dp }
                })
            }
            body.addView(row)
        }
        body.addView(AndroidUi.label(this, "Custom bands · ±12 dB", 15f, bold = true).apply { setPadding(0, 12.dp, 0, 4.dp) })
        EqualizerPolicy.labels.forEachIndexed { index, label ->
            val value = AndroidUi.label(this, equalizerLevelLabel(currentLevels[index]), 12f, AndroidUi.SECONDARY_TEXT)
            body.addView(AndroidUi.label(this, label, 13f, AndroidUi.PRIMARY_TEXT, bold = true))
            body.addView(value)
            body.addView(SeekBar(this).apply {
                max = (EqualizerPolicy.MAX_MILLIBELS - EqualizerPolicy.MIN_MILLIBELS) / EqualizerPolicy.STEP_MILLIBELS
                progress = ((currentLevels[index] - EqualizerPolicy.MIN_MILLIBELS) / EqualizerPolicy.STEP_MILLIBELS).coerceIn(0, max)
                progressTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
                thumbTintList = android.content.res.ColorStateList.valueOf(AndroidUi.ACCENT)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) value.text = equalizerLevelLabel(EqualizerPolicy.MIN_MILLIBELS + progress * EqualizerPolicy.STEP_MILLIBELS)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        val bar = seekBar ?: return
                        currentLevels = currentLevels.toMutableList().apply {
                            this[index] = EqualizerPolicy.MIN_MILLIBELS + bar.progress * EqualizerPolicy.STEP_MILLIBELS
                        }
                        AudioSettingsStore.write(this@MainActivity, AudioSettingsStore.read(this@MainActivity).copy(levelsMillibels = currentLevels))
                    }
                })
            })
        }
    }

    private fun openAudioSettings() {
        audioSettingsReturnDestination = if (activeDestination == "account") "account" else "now_playing"
        showDestination("audio_settings")
    }

    private fun equalizerLevelLabel(levelMillibels: Int): String = String.format(Locale.ROOT, "%+.1f dB", levelMillibels / 100f)

    private fun renderQueue(body: LinearLayout) {
        val player = controller
        if (player == null || player.mediaItemCount == 0) {
            body.addView(emptyState("Queue is empty", "Choose a track or collection to start playback."))
            body.addView(AndroidUi.action(this, "Browse Library", primary = true) { showDestination("library") })
            return
        }
        val currentIndex = player.currentMediaItemIndex
        val upcomingDurations = (currentIndex + 1 until player.mediaItemCount).map { index ->
            player.getMediaItemAt(index).mediaMetadata.extras?.getLong("duration_seconds")?.coerceAtLeast(0L) ?: 0L
        }
        body.addView(AndroidUi.label(this, "${CountLabels.tracks(player.mediaItemCount)} · ${DurationSummary.fromSeconds(upcomingDurations).label} remaining", 13f, AndroidUi.SECONDARY_TEXT).apply { setPadding(2.dp, 0, 2.dp, 8.dp) })
        val clear = AndroidUi.action(this, "Clear upcoming tracks") {
            val active = controller ?: return@action
            val from = (active.currentMediaItemIndex + 1).coerceIn(0, active.mediaItemCount)
            if (from >= active.mediaItemCount) status.text = "There are no upcoming tracks to clear."
            else AlertDialog.Builder(this).setTitle("Clear upcoming tracks?")
                .setMessage("This keeps the current track and removes only later queue entries. Saved playlists are unchanged.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ -> active.removeMediaItems(from, active.mediaItemCount); if (activeDestination == "queue") renderDestination("queue") }.show()
        }
        body.addView(clear)
        addSectionTitle(body, "Now playing")
        body.addView(queueRow(player, currentIndex))
        if (currentIndex + 1 < player.mediaItemCount) {
            addSectionTitle(body, "Up next")
            (currentIndex + 1 until player.mediaItemCount).forEach { index -> body.addView(queueRow(player, index)) }
        }
        if (currentIndex > 0) {
            addSectionTitle(body, "Earlier in this queue")
            (0 until currentIndex).forEach { index -> body.addView(queueRow(player, index)) }
        }
    }

    private fun queueRow(player: Player, index: Int): LinearLayout {
        val item = player.getMediaItemAt(index)
        val title = item.mediaMetadata.title?.toString().orEmpty().ifBlank { "Untitled track" }
        val artist = item.mediaMetadata.artist?.toString().orEmpty().ifBlank { "Unknown artist" }
        val current = index == player.currentMediaItemIndex
        val seconds = item.mediaMetadata.extras?.getLong("duration_seconds") ?: 0L
        val play = { controller?.let { active -> active.seekToDefaultPosition(index); active.play(); renderDestination(activeDestination) }; Unit }
        return listRow(
            trackArtwork(item.mediaId, current), title, AndroidUi.trackMeta(artist, seconds), current,
            if (current) "Now playing $title by $artist" else "Play $title by $artist", play,
        ).apply {
            if (!current) addView(AndroidUi.iconAction(this@MainActivity, R.drawable.ic_more, "Queue actions for $title") { showQueueActions(index, title, artist, play) })
        }
    }

    private fun showQueueActions(index: Int, title: String, artist: String, onPlay: () -> Unit) {
        val player = controller ?: return
        val mediaId = player.getMediaItemAt(index).mediaId
        val current = player.currentMediaItemIndex
        val actions = buildList {
            add("Play now")
            if (index > current + 1) { add("Play next"); add("Move up") }
            if (index > current && index < player.mediaItemCount - 1) add("Move down")
            add("Remove from queue")
        }
        showContextActionSheet(title, actions, artist) { choice ->
            // Playback can move on while the sheet is open; never act on a different track.
            val active = controller?.takeIf { index < it.mediaItemCount && it.getMediaItemAt(index).mediaId == mediaId } ?: return@showContextActionSheet
            when (actions[choice]) {
                "Play now" -> onPlay()
                "Play next" -> moveQueueItem(index, active.currentMediaItemIndex + 1)
                "Move up" -> moveQueueItem(index, index - 1)
                "Move down" -> moveQueueItem(index, index + 1)
                "Remove from queue" -> { active.removeMediaItem(index); renderDestination(activeDestination) }
            }
        }
    }

    private fun moveQueueItem(from: Int, to: Int) {
        val player = controller ?: return
        if (!PlaybackQueuePolicy.canMoveUpcoming(from, to, player.currentMediaItemIndex, player.mediaItemCount)) return
        player.moveMediaItem(from, to)
        renderDestination(activeDestination)
    }

    private fun cycleRepeatMode() {
        val player = controller ?: return
        player.repeatMode = RepeatModePolicy.next(player.repeatMode)
        updateNowPlaying(player)
    }

    private fun repeatLabel(mode: Int): String = when (mode) {
        Player.REPEAT_MODE_ALL -> "Repeat all · on"
        Player.REPEAT_MODE_ONE -> "Repeat one · on"
        else -> "Repeat · off"
    }

    private fun updateNowPlaying(player: Player) {
        if (!::nowPlayingTitle.isInitialized || activeDestination != "now_playing") return
        val item = player.currentMediaItem
        nowPlayingTitle.text = item?.mediaMetadata?.title?.toString().orEmpty().ifBlank { "Nothing playing" }
        nowPlayingArtist.text = if (item == null) "Choose a track to start listening" else item.mediaMetadata.artist?.toString().orEmpty().ifBlank { "Unknown artist" }
        val toggleLabel = if (player.isPlaying) "Pause" else "Play"
        AndroidUi.setIcon(nowPlayingToggle, if (player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play, AndroidUi.ON_ACCENT)
        nowPlayingToggle.contentDescription = toggleLabel
        nowPlayingState.text = when {
            item == null -> "Idle"
            player.playbackState == Player.STATE_BUFFERING -> "Buffering…"
            player.playbackState == Player.STATE_ENDED -> "Track ended"
            player.isPlaying -> if (item.localConfiguration?.uri?.scheme == "file") "Playing offline" else "Streaming"
            else -> "Paused"
        }
        val duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val position = player.currentPosition.coerceAtLeast(0L)
        nowPlayingSeek.isEnabled = duration > 0
        if (!nowPlayingSeek.isPressed) nowPlayingSeek.progress = if (duration > 0) (position * 1000L / duration).toInt().coerceIn(0, 1000) else 0
        nowPlayingTime.text = "${AndroidUi.duration(position / 1000L)} / ${AndroidUi.duration(duration / 1000L)}"
        nowPlayingRepeat.contentDescription = repeatLabel(player.repeatMode)
        AndroidUi.setIcon(
            nowPlayingRepeat,
            if (player.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            if (player.repeatMode == Player.REPEAT_MODE_OFF) AndroidUi.SECONDARY_TEXT else AndroidUi.ACCENT,
        )
        updatePhoneVolume()
    }

    /** Mirrors the phone's media volume, including changes made with the hardware buttons. */
    private fun updatePhoneVolume() {
        if (!::nowPlayingVolume.isInitialized || activeDestination != "now_playing") return
        nowPlayingVolume.isEnabled = !audioManager.isVolumeFixed
        if (audioManager.isVolumeFixed) {
            nowPlayingVolumeLabel.text = "Volume is controlled by the connected device"
            return
        }
        val min = if (Build.VERSION.SDK_INT >= 28) audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        nowPlayingVolumeLabel.text = PhoneVolumePolicy.label(volume, min, max)
        if (nowPlayingVolume.isPressed) return
        nowPlayingVolume.min = min
        nowPlayingVolume.max = max
        nowPlayingVolume.progress = volume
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
                status.text = syncStatus("Signed in · ${CountLabels.tracks(tracks.size)}", latestSyncReport)
                connectController()
            } catch (error: Exception) {
                status.text = ConnectionErrors.message(error, "Could not connect to the server.")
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
            artwork.reset()
            dockArtTrackId = null
            selectedTrackIds.clear()
            selectedDownloadedTrackIds.clear()
            downloadedSearchQuery = ""
            bulkDownloadRemovalRunning = false
            accountId = ""
            playlists = emptyList()
            offlineMode = false
            offlineAvailabilityReady = false
            offlineAvailabilityLoading = false
            offlineAvailabilityGeneration++
            verifiedOfflineTrackIds.clear()
            appShellVisible = false
            songs.removeAllViews()
            filters.removeAllViews()
            showLoginScreen("Signed out. The Android device session was revoked.")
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
                status.text = syncStatus("Reconnected · ${CountLabels.tracks(tracks.size)}", latestSyncReport)
                connectController()
            } catch (error: Exception) {
                status.text = ConnectionErrors.message(error, "Reconnect failed. Sign in again when the server is reachable.")
            }
        }
    }

    private fun showTracks() {
        songs.removeAllViews()
        val nextVisibleTracks = visibleLibraryTracks()
        if (visibleTracks.map { it.id } != nextVisibleTracks.map { it.id }) libraryPageLimit = LIBRARY_PAGE_SIZE
        visibleTracks = nextVisibleTracks
        libraryRenderedItemCount = 0
        updateLibraryDownloadAction()
        showLibraryActions()
        if (::librarySummary.isInitialized) {
            val durationSummary = DurationSummary.fromSeconds(visibleTracks.map { it.durationSeconds })
            val selectedText = if (selectedTrackIds.isEmpty()) "" else " · ${selectedTrackIds.size} selected (${TrackSelectionPolicy.visibleCount(selectedTrackIds, visibleTracks.map { it.id })} visible)"
            val ruleText = libraryRuleTrackIds?.let { " · Advanced rules (${it.size} matches)" }.orEmpty()
            librarySummary.text = "${CountLabels.tracks(visibleTracks.size)} · ${durationSummary.label} · sorted by $librarySortField ${if (librarySortAscending) "↑" else "↓"}$ruleText$selectedText"
        }
        if (visibleTracks.isEmpty()) {
            songs.addView(emptyState(if (tracks.isEmpty()) "Your library is empty" else "No tracks match these filters", if (tracks.isEmpty()) "Connect to the server and import music from the browser." else "Clear a filter or search for a different title or artist."))
            return
        }
        val selected = selectedLibraryGroup
        if (selected != null) {
            songs.addView(AndroidUi.action(this, "Back to ${libraryMode.replaceFirstChar { it.uppercase() }}") {
                selectedLibraryGroup = null
                selectedTag = null
                renderDestination("library")
            })
            songs.addView(AndroidUi.label(this, selected.name, 18f, bold = true).apply { setPadding(3.dp, 10.dp, 3.dp, 2.dp) })
            songs.addView(AndroidUi.label(
                this,
                "${CountLabels.tracks(visibleTracks.size)} · ${DurationSummary.fromSeconds(visibleTracks.map { it.durationSeconds }).label}",
                13f,
                AndroidUi.SECONDARY_TEXT,
            ).apply { setPadding(3.dp, 0, 3.dp, 8.dp) })
            if (!offlineMode) {
                songs.addView(AndroidUi.action(this, "Add to playlists") { showPlaylistPicker(visibleTracks) }.apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = 8.dp
                    }
                })
            }
            appendLibraryPage(visibleTracks, "track") { track -> songs.addView(trackRow(track, showDownload = !offlineMode) { playTracks(visibleTracks, track.id, selected.name) }) }
            return
        }
        val filteredCollectionTitle = when {
            favoritesOnly -> "Favorites"
            downloadedOnly -> "Downloaded tracks"
            selectedCollectionId != null -> "Collection"
            libraryRuleTrackIds != null -> "Filtered tracks"
            else -> null
        }
        if (filteredCollectionTitle != null) {
            songs.addView(AndroidUi.label(this, filteredCollectionTitle, 18f, bold = true).apply { setPadding(3.dp, 10.dp, 3.dp, 2.dp) })
            songs.addView(AndroidUi.label(
                this,
                "${CountLabels.tracks(visibleTracks.size)} · ${DurationSummary.fromSeconds(visibleTracks.map { it.durationSeconds }).label}",
                13f,
                AndroidUi.SECONDARY_TEXT,
            ).apply { setPadding(3.dp, 0, 3.dp, 8.dp) })
            if (!offlineMode && visibleTracks.isNotEmpty()) {
                songs.addView(AndroidUi.action(this, "Add to playlists") { showPlaylistPicker(visibleTracks) }.apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = 8.dp
                    }
                })
            }
            appendLibraryPage(visibleTracks, "track") { track -> songs.addView(trackRow(track, showDownload = !offlineMode) { playTracks(visibleTracks, track.id, filteredCollectionTitle) }) }
            return
        }
        when (libraryMode) {
            "artists" -> appendLibraryPage(LibraryBrowserModel.artists(visibleTracks), "artist", ::addLibraryGroup)
            "albums" -> appendLibraryPage(LibraryBrowserModel.albums(visibleTracks), "album", ::addLibraryGroup)
            "tags" -> {
                val groups = LibraryBrowserModel.tags(visibleTracks)
                if (groups.isEmpty()) songs.addView(emptyState("No personal tags yet", "Tags assigned in the browser will be available here."))
                appendLibraryPage(groups, "tag", ::addLibraryGroup)
            }
            else -> appendLibraryPage(visibleTracks, "track") { track -> songs.addView(trackRow(track, showDownload = !offlineMode) { playTracks(visibleTracks, track.id, "Library") }) }
        }
    }

    private fun <T> appendLibraryPage(items: List<T>, itemLabel: String = "track", renderItem: (T) -> Unit) {
        val end = minOf(items.size, libraryPageLimit, libraryRenderedItemCount + LIBRARY_PAGE_SIZE)
        for (index in libraryRenderedItemCount until end) renderItem(items[index])
        libraryRenderedItemCount = end
        if (end >= items.size) return
        if (end < libraryPageLimit) {
            appendLibraryPage(items, itemLabel, renderItem)
            return
        }

        val nextLimit = minOf(items.size, libraryRenderedItemCount + LIBRARY_PAGE_SIZE)
        val nextCount = nextLimit - end
        val remaining = items.size - end
        lateinit var loadMore: TextView
        loadMore = AndroidUi.action(this, "Load more · ${CountLabels.of(nextCount, itemLabel)}") {
            songs.removeView(loadMore)
            libraryPageLimit = nextLimit
            appendLibraryPage(items, itemLabel, renderItem)
        }.apply {
            contentDescription = "Load the next ${CountLabels.of(nextCount, itemLabel)}; ${CountLabels.of(remaining, itemLabel)} remaining"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 4.dp
                bottomMargin = 12.dp
            }
        }
        songs.addView(loadMore)
    }

    private fun showLibraryActions() {
        if (!::libraryActions.isInitialized) return
        libraryActions.removeAllViews()
        if (selectedTrackIds.isEmpty()) {
            val filtered = favoritesOnly || downloadedOnly || selectedCollectionId != null || libraryRuleTrackIds != null
            libraryActions.addView(AndroidUi.withIcon(AndroidUi.action(this, "Play all", primary = true) {
                playTracks(visibleTracks, null, selectedLibraryGroup?.name ?: "Library")
            }, R.drawable.ic_play))
            libraryActions.addView(AndroidUi.iconAction(this, R.drawable.ic_shuffle, "Shuffle") { showSmartShuffle() }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 4.dp }
            })
            libraryActions.addView(AndroidUi.iconAction(this, R.drawable.ic_sort, "Sort") { showLibrarySortOptions() })
            libraryActions.addView(AndroidUi.iconAction(this, R.drawable.ic_filter, "Open library filters", if (filtered) AndroidUi.ACCENT else AndroidUi.SECONDARY_TEXT) { openLibraryFilters() })
            libraryActions.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            libraryActions.addView(AndroidUi.label(this, "Select", 13f, AndroidUi.SECONDARY_TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                minHeight = 48.dp
                setPadding(12.dp, 0, 4.dp, 0)
                isClickable = true; isFocusable = true; contentDescription = "Select"
                setOnClickListener { selectVisibleTracks() }
            })
            return
        }
        val selected = AndroidUi.label(this, "${CountLabels.of(selectedTrackIds.size, "selected track")}", 12f, AndroidUi.ACCENT, bold = true).apply { gravity = Gravity.CENTER; contentDescription = "${CountLabels.tracks(selectedTrackIds.size)} selected" }
        libraryActions.addView(selected, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        libraryActions.addView(AndroidUi.action(this, "Select visible") { selectVisibleTracks() }.apply { layoutParams = weightedAction(5.dp) })
        libraryActions.addView(AndroidUi.action(this, "Actions") { showSelectedActions() }.apply { layoutParams = weightedAction(5.dp) })
        libraryActions.addView(AndroidUi.action(this, "Done") { clearTrackSelection() }.apply { layoutParams = weightedAction(5.dp) })
    }

    private fun weightedAction(leftMargin: Int = 0) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (leftMargin > 0) this.leftMargin = leftMargin }

    private fun updateLibraryDownloadAction() {
        val action = libraryDownloadAction ?: return
        val targets = if (libraryMode == "tracks" || selectedLibraryGroup != null) visibleLibraryTracks() else emptyList()
        val isWholeLibrary = libraryMode == "tracks" && selectedLibraryGroup == null &&
            searchInput.text.isNullOrBlank() && !favoritesOnly && !downloadedOnly &&
            selectedCollectionId == null && libraryRuleTrackIds == null && targets.size == tracks.size
        val hasMissingDownloads = !offlineAvailabilityReady || targets.any { it.id !in verifiedOfflineTrackIds }
        action.visibility = if (!offlineMode && targets.isNotEmpty() && (bulkDownloadRunning || hasMissingDownloads)) View.VISIBLE else View.GONE
        action.text = if (bulkDownloadRunning) "Stop after current track" else if (isWholeLibrary) {
            "Download all songs · ${targets.size}"
        } else {
            "Download ${CountLabels.tracks(targets.size)} from this view"
        }
        action.contentDescription = action.text.toString()
        action.setOnClickListener {
            if (bulkDownloadRunning) {
                bulkDownloadStopRequested = true
                status.text = "Will stop after the current track finishes downloading."
            } else {
                confirmDownloadTracks(targets, if (isWholeLibrary) "library" else "current view", isWholeLibrary)
            }
        }
    }

    private fun selectVisibleTracks() {
        val updated = TrackSelectionPolicy.selectVisible(selectedTrackIds, visibleTracks.map { it.id })
        selectedTrackIds.clear()
        selectedTrackIds.addAll(updated)
        showTracks()
    }

    private fun toggleTrackSelection(id: String) {
        val updated = TrackSelectionPolicy.toggle(selectedTrackIds, id)
        selectedTrackIds.clear()
        selectedTrackIds.addAll(updated)
        showTracks()
    }

    private fun clearTrackSelection() {
        selectedTrackIds.clear()
        showTracks()
    }

    private fun showSelectedActions() {
        val selected = tracks.filter { it.id in selectedTrackIds }
        if (selected.isEmpty()) { clearTrackSelection(); return }
        val actions = mutableListOf("Play selected", "Play next", "Add to queue")
        if (!offlineMode) actions.addAll(listOf("Download selected", "Add to playlist", "Add to favorites", "Replace personal tags"))
        showContextActionSheet("${CountLabels.of(selected.size, "selected track")}", actions) { index ->
            when (actions[index]) {
                "Play selected" -> playTracks(selected, null, "Selected tracks")
                "Play next" -> enqueueTracks(selected, playNext = true)
                "Add to queue" -> enqueueTracks(selected, playNext = false)
                "Download selected" -> confirmDownloadTracks(selected, "selected tracks")
                "Add to playlist" -> showPlaylistPicker(selected)
                "Add to favorites" -> favoriteSelected(selected)
                "Replace personal tags" -> editSelectedTags(selected)
            }
        }
    }

    private fun favoriteSelected(selected: List<Track>) {
        if (offlineMode) return
        val updatedIds = mutableListOf<String>()
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    selected.filterNot { it.favorite }.forEach { track -> api.setFavorite(track.id, true); updatedIds.add(track.id) }
                }
                if (updatedIds.isNotEmpty()) replaceTracks(updatedIds) { it.copy(favorite = true) }
                invalidateAccountDerivedData()
                status.text = "Added ${CountLabels.tracks(updatedIds.size)} to favorites."
            } catch (error: Exception) {
                if (updatedIds.isNotEmpty()) {
                    replaceTracks(updatedIds) { it.copy(favorite = true) }
                    invalidateAccountDerivedData()
                }
                status.text = "Updated ${CountLabels.favorites(updatedIds.size)} of ${CountLabels.favorites(selected.size)}. ${error.message.orEmpty()}"
            }
        }
    }

    private fun editSelectedTags(selected: List<Track>) {
        if (offlineMode) return
        val input = EditText(this).apply { hint = "One tag per line"; minLines = 3; maxLines = 8; setTextColor(AndroidUi.PRIMARY_TEXT); setHintTextColor(AndroidUi.SECONDARY_TEXT) }
        AlertDialog.Builder(this).setTitle("Replace tags on ${CountLabels.tracks(selected.size)}").setMessage("This replaces personal tags for each selected track.")
            .setView(input).setPositiveButton("Save") { _, _ ->
                val tags = input.text.toString().lineSequence().map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase(Locale.ROOT) }.toList()
                lifecycleScope.launch {
                    try {
                        val changed = withContext(Dispatchers.IO) { api.replaceTrackTags(selected.map { it.id }, tags) }
                        replaceTracks(changed) { it.copy(tags = tags) }
                        invalidateAccountDerivedData()
                        status.text = "Saved tags on ${CountLabels.tracks(changed.size)}."
                    } catch (error: Exception) { status.text = ConnectionErrors.message(error, "Could not save tags.") }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun replaceTracks(ids: Set<String>, update: (Track) -> Track) = replaceTracks(ids.toList(), update)

    private fun replaceTracks(ids: List<String>, update: (Track) -> Track) {
        val idSet = ids.toSet()
        tracks = tracks.map { if (it.id in idSet) update(it) else it }
        selectedLibraryGroup = selectedLibraryGroup?.let { group -> group.copy(tracks = group.tracks.map { if (it.id in idSet) update(it) else it }) }
        homeCollectionTracks = homeCollectionTracks.map { if (it.id in idSet) update(it) else it }
        if (appShellVisible && activeDestination == "library") showTracks()
    }

    private fun addLibraryGroup(group: LibraryEntityGroup) {
        val card = AndroidUi.card(this)
        card.addView(AndroidUi.label(this, group.name, 15f, bold = true).apply {
            isClickable = true; isFocusable = true; contentDescription = "Browse ${group.name}"
            setOnClickListener { selectLibraryGroup(group) }
        })
        card.addView(AndroidUi.label(this, "${CountLabels.tracks(group.tracks.size)} · ${DurationSummary.fromSeconds(group.tracks.map { it.durationSeconds }).label}", 12f, AndroidUi.SECONDARY_TEXT).apply { setPadding(0, 3.dp, 0, 8.dp) })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(AndroidUi.action(this, "View tracks") { selectLibraryGroup(group) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(AndroidUi.action(this, "Play", primary = true) { playTracks(group.tracks, null, group.name) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 7.dp }
        })
        card.addView(actions)
        songs.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 7.dp })
    }

    private fun selectLibraryGroup(group: LibraryEntityGroup) {
        selectedLibraryGroup = group
        if (libraryMode == "tags") selectedTag = group.name
        showTracks()
    }

    private fun showLibrarySortOptions() {
        val choices = listOf("Title (A–Z)", "Title (Z–A)", "Artist (A–Z)", "Artist (Z–A)", "Album (A–Z)", "Album (Z–A)", "Duration (shortest)", "Duration (longest)", "Play count (low to high)", "Play count (high to low)")
        val selected = (listOf("Title", "Artist", "Album", "Duration", "Play count").indexOf(librarySortField).coerceAtLeast(0) * 2) + if (librarySortAscending) 0 else 1
        AlertDialog.Builder(this).setTitle("Sort library").setSingleChoiceItems(choices.toTypedArray(), selected) { dialog, index ->
            librarySortField = when (index / 2) { 0 -> "Title"; 1 -> "Artist"; 2 -> "Album"; 3 -> "Duration"; else -> "Play count" }
            librarySortAscending = index % 2 == 0
            showTracks()
            dialog.dismiss()
        }.setNegativeButton("Close", null).show()
    }

    private fun showFilters() {
        filters.removeAllViews()
        val activeFilters = listOf(favoritesOnly || downloadedOnly, selectedCollectionId != null, libraryRuleTrackIds != null).count { it }
        showLibraryActions()
        if (activeFilters == 0 && !libraryRuleLoading) return
        val label = if (libraryRuleLoading) "Filters · Applying rules…" else "Filters · $activeFilters active"
        filters.addView(AndroidUi.action(this, label) { openLibraryFilters() }.apply {
            contentDescription = if (activeFilters == 0) "Open library filters" else "Open library filters, $activeFilters active"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 6.dp }
        })
    }

    private fun openLibraryFilters() {
        val dialogContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp, 8.dp, 18.dp, 4.dp)
        }
        dialogContent.addView(AndroidUi.label(this, "Show", 13f, AndroidUi.SECONDARY_TEXT, bold = true).apply { setPadding(2.dp, 0, 2.dp, 6.dp) })
        val quickFilters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        lateinit var dialog: AlertDialog
        listOf("All" to (!favoritesOnly && !downloadedOnly), "Favorites" to favoritesOnly, "Offline" to downloadedOnly).forEach { (name, selected) ->
            quickFilters.addView(AndroidUi.action(this, name, primary = selected) {
                favoritesOnly = name == "Favorites"
                downloadedOnly = name == "Offline"
                dialog.dismiss()
                showFilters()
                showTracks()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 5.dp }; minHeight = 44.dp })
        }
        dialogContent.addView(quickFilters, matchWrap())
        if (!offlineMode && libraryCollections.isNotEmpty()) {
            val selectedName = libraryCollections.firstOrNull { it.id == selectedCollectionId }?.name ?: "All accessible music"
            dialogContent.addView(AndroidUi.action(this, "Collection · $selectedName") {
                dialog.dismiss()
                showCollectionScopePicker()
            }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp } })
        }
        dialogContent.addView(AndroidUi.action(this, when {
            libraryRuleLoading -> "Applying rules…"
            libraryRuleTrackIds != null -> "Advanced rules · ${libraryRuleTrackIds?.size ?: 0} matches"
            else -> "Advanced rules"
        }, primary = libraryRuleTrackIds != null) {
            dialog.dismiss()
            openLibraryRuleFilter()
        }.apply {
            isEnabled = !offlineMode && !libraryRuleLoading
            contentDescription = if (libraryRuleTrackIds != null) "Edit advanced library rules" else "Add advanced library rules"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp }
        })
        val hasActiveFilters = favoritesOnly || downloadedOnly || selectedCollectionId != null || libraryRuleTrackIds != null
        if (hasActiveFilters) dialogContent.addView(AndroidUi.action(this, "Clear filters") {
            favoritesOnly = false
            downloadedOnly = false
            selectedCollectionId = null
            selectedLibraryGroup = null
            selectedTag = null
            libraryRuleGeneration++
            libraryRuleSet = null
            libraryRuleTrackIds = null
            libraryRuleLoading = false
            dialog.dismiss()
            showFilters()
            showTracks()
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8.dp } })
        dialog = AlertDialog.Builder(this).setTitle("Library filters").setView(dialogContent).setNegativeButton("Close", null).create()
        dialog.show()
    }

    private fun openLibraryRuleFilter() {
        if (offlineMode || libraryRuleLoading) return
        val rules = libraryRuleSet ?: JSONObject().put("logic", "and").put("rules", org.json.JSONArray()).put("limit", 5000)
        runCatching {
            NativeSmartRuleEditorDialog(this, playlists, "", rules, titleOverride = "Advanced library rules", requireName = false) { _, editedRules ->
                val owner = accountId
                val server = api.serverUrl()
                val generation = ++libraryRuleGeneration
                libraryRuleLoading = true
                showFilters()
                lifecycleScope.launch {
                    try {
                        val matchedIds = withContext(Dispatchers.IO) { api.queryLibraryTrackIds(editedRules) }
                        if (generation != libraryRuleGeneration || owner != accountId || server != api.serverUrl() || offlineMode) return@launch
                        libraryRuleSet = JSONObject(editedRules.toString())
                        libraryRuleTrackIds = matchedIds
                        status.text = "Advanced filter matched ${CountLabels.tracks(matchedIds.size)}."
                    } catch (error: Exception) {
                        if (generation == libraryRuleGeneration && owner == accountId && server == api.serverUrl() && !offlineMode) status.text = ConnectionErrors.message(error, "Could not apply library rules.")
                    } finally {
                        if (generation == libraryRuleGeneration && owner == accountId && server == api.serverUrl() && !offlineMode) {
                            libraryRuleLoading = false
                            showFilters()
                            showTracks()
                        }
                    }
                }
            }.show()
        }.onFailure { error -> status.text = ConnectionErrors.message(error, "Could not open library rules.") }
    }

    private fun showCollectionScopePicker() {
        if (offlineMode || libraryCollections.isEmpty()) return
        val selected = libraryCollections.indexOfFirst { it.id == selectedCollectionId } + 1
        val labels = listOf("All accessible music") + libraryCollections.map { it.name }
        AlertDialog.Builder(this).setTitle("Browse collection")
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, index ->
                selectedCollectionId = libraryCollections.getOrNull(index - 1)?.id
                selectedLibraryGroup = null
                selectedTag = null
                showTracks()
                renderDestination("library")
                dialog.dismiss()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun showLibrary(library: LibrarySnapshot, offline: Boolean) {
        libraryRuleGeneration++
        libraryRuleSet = null
        libraryRuleTrackIds = null
        libraryRuleLoading = false
        val accountChanged = accountId != library.userId
        val serverChanged = statisticsServerUrl.isNotBlank() && statisticsServerUrl != api.serverUrl()
        val reconnectingFromOffline = offlineMode && !offline
        if (accountChanged || serverChanged || reconnectingFromOffline) {
            storageUsageGeneration++
            storageUsage = null
            storageUsageAccountId = ""
            storageUsageServerUrl = ""
            storageUsageLoadingFor = null
            storageUsageError = null
            statisticsRequestGeneration++
            statisticsLoadingFor = null
            statistics = null
            statisticsError = null
            statisticsAccountId = ""
            statisticsActivityGeneration++
            statisticsActivity = null
            statisticsActivityAccountId = ""
            statisticsActivityServerUrl = ""
            statisticsActivityLoadingFor = null
            statisticsActivityError = null
            if (accountChanged || serverChanged) {
                statisticsPeriod = "30d"
                statisticsMetric = "listened_ms"
            }
            homeRequestGeneration++
            homeLoadingFor = null
            homePreferencesAccountId = ""
            homeError = null
            homeSections.clear()
            homeRules = emptyMap()
            homeDefaultRules = emptyMap()
            homeSmartPlaylists = emptyList()
            homeShortcuts = HomeShortcutSelection.defaultIds
            pendingHomeShortcuts = HomeShortcutSelection.defaultIds.toMutableList()
            homeCollectionTitle = ""
            homeCollectionTracks = emptyList()
            pendingHomeRuleChanges.clear()
            homeSaving = false
        }
        if (offline) {
            homeRules = emptyMap()
            homeDefaultRules = emptyMap()
            pendingHomeRuleChanges.clear()
        }
        if (offline && homeSections.isEmpty()) {
            homeSections.addAll(HomeSectionSelection.offlineDefaults)
        }
        tracks = library.tracks
        artwork.reset()
        dockArtTrackId = null
        accountId = library.userId
        if (offline) homePreferencesAccountId = accountId
        playlists = library.playlists
        libraryCollections = if (offline) emptyList() else library.collections
        offlineMode = offline
        favoritesOnly = false
        downloadedOnly = false
        selectedPlaylistId = null
        selectedLibraryGroup = null
        selectedTag = null
        if (accountChanged || serverChanged || reconnectingFromOffline || offline) selectedCollectionId = null
        selectedTrackIds.clear()
        verifiedOfflineTrackIds.clear()
        offlineAvailabilityReady = false
        offlineAvailabilityLoading = false
        offlineAvailabilityGeneration++
        detach(searchInput)
        searchInput.setText("")
        if (offline) activeDestination = "downloads" else if (!appShellVisible) activeDestination = "home"
        if (!appShellVisible) buildAppShell() else showDestination(activeDestination)
        refreshOfflineAvailability()
    }

    private fun openOfflineLibrary(restoreDestination: String? = null, restorePlaylistId: String? = null) {
        val savedAccount = api.savedAccountId()
        val snapshot = offlineStore.cachedSnapshot(savedAccount, onlyOfflineTracks = true)
        if (snapshot == null || snapshot.tracks.isEmpty()) {
            if (api.savedAccountId().isBlank()) { showLoginScreen("No saved account is available for offline music."); return }
            status.text = "No downloaded tracks are available offline yet. Connect once and download music first."
            return
        }
        showLibrary(snapshot, true)
        selectedPlaylistId = restorePlaylistId?.takeIf { id -> playlists.any { it.id == id } }
        val destination = restoreDestination?.takeIf { it in RESTORABLE_DESTINATIONS }
        if (destination != null && destination != activeDestination) showDestination(destination)
        status.text = listOfNotNull("Offline library · ${CountLabels.of(snapshot.tracks.size, "downloaded track")}", offlineStore.backgroundSyncFailureMessage(savedAccount)).joinToString(" · ")
        connectController()
    }

    private fun refreshLibraryAndSync(): LibrarySnapshot {
        val snapshot = api.loadLibrary()
        api.registerDevice(snapshot.userId)
        offlineStore.saveSnapshot(snapshot.userId, snapshot)
        latestListeningSyncIssue = null
        runCatching { api.syncListeningEvents(offlineStore.pendingEvents(snapshot.userId)) }
            .onSuccess { listeningReport ->
                offlineStore.removeAcceptedEvents(listeningReport.accepted)
                latestListeningSyncIssue = OfflineSyncStatusPolicy.rejectedPlaysMessage(listeningReport.rejected.size)
            }
            .onFailure {
                if (offlineStore.pendingEvents(snapshot.userId).isNotEmpty()) {
                    latestListeningSyncIssue = "Plays not synced yet, kept on this phone"
                }
        }
        latestSyncReport = offlineStore.syncSelectedPlaylists(api, snapshot.userId, snapshot) { title, done, total ->
            runOnUiThread { status.text = if (total > 0) "Syncing $title · ${done * 100 / total}%" else "Syncing $title…" }
        }
        if (latestSyncReport.failures.isNotEmpty()) offlineStore.setBackgroundSyncFailed(snapshot.userId, true)
        else if (!latestSyncReport.deferredByWifiOnly) offlineStore.setBackgroundSyncFailed(snapshot.userId, false)
        // Read after this sync so an earlier failure is not shown once it has been resolved.
        latestBackgroundSyncIssue = offlineStore.backgroundSyncFailureMessage(snapshot.userId)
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

    private fun trySavedSession(restoreDestination: String? = null) {
        if (api.savedAccountId().isBlank() || api.serverUrl().isBlank()) return
        status.text = "Reconnecting to your library…"
        lifecycleScope.launch {
            try {
                val library = withContext(Dispatchers.IO) { refreshLibraryAndSync() }
                showLibrary(library, offline = false)
                val destination = restoreDestination?.takeIf { it in RESTORABLE_DESTINATIONS }
                if (destination != null && destination != activeDestination) showDestination(destination)
                status.text = syncStatus("Connected · ${CountLabels.tracks(library.tracks.size)}", latestSyncReport)
                connectController()
            } catch (error: Exception) {
                showLoginScreen(ConnectionErrors.message(error, "Reconnect failed. Sign in when the server is available."))
            }
        }
    }

    private fun visibleLibraryTracks(): List<Track> {
        val query = if (::searchInput.isInitialized) searchInput.text.toString().trim() else ""
        val source = selectedLibraryGroup?.tracks ?: tracks
        val scopedIds = LibraryBrowserModel.collectionScopeIds(selectedCollectionId, libraryCollections)
        return LibraryBrowserModel.visible(source, query, favoritesOnly, downloadedOnly, offlineMode, verifiedOfflineTrackIds, selectedTag, librarySortField, librarySortAscending, scopedIds, libraryRuleTrackIds)
    }

    private fun detach(view: View) { (view.parent as? ViewGroup)?.removeView(view) }

    private fun formatDuration(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        val minutes = safe / 60
        val hours = minutes / 60
        return if (hours > 0) "${hours}h ${minutes % 60}m" else AndroidUi.duration(safe)
    }

    private fun setFavoriteIcon(view: TextView, favorite: Boolean) = AndroidUi.setIcon(
        view,
        if (favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
        if (favorite) AndroidUi.ACCENT else AndroidUi.SECONDARY_TEXT,
    )

    private fun updatePlaybackDock() {
        if (!::dockTrack.isInitialized) return
        val player = controller
        val item = player?.currentMediaItem
        val title = item?.mediaMetadata?.title?.toString().orEmpty()
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        dockTrack.text = title.ifBlank { "Nothing playing" }
        val artId = item?.mediaId.orEmpty()
        if (artId != dockArtTrackId) {
            dockArtTrackId = artId
            dockArt.removeAllViews()
            dockArt.addView(trackArtwork(artId, current = true))
        }
        dockTrack.contentDescription = if (item == null) "Nothing playing" else "Open Now Playing: ${title.ifBlank { "Untitled track" }}"
        dockArtist.text = if (item == null) "Choose a track to start listening" else listOfNotNull(
            artist.takeIf { it.isNotBlank() },
            if (item.localConfiguration?.uri?.scheme == "file") "Offline" else "Streaming"
        ).joinToString(" · ").ifBlank { "Playing from your library" }
        dockArtist.contentDescription = if (item == null) "Choose a track to start listening" else "Open Now Playing for ${title.ifBlank { "Untitled track" }}"
        val currentTrack = item?.mediaId?.let { id -> tracks.firstOrNull { it.id == id } }
        dockFavorite.visibility = if (currentTrack != null && !offlineMode) View.VISIBLE else View.GONE
        setFavoriteIcon(dockFavorite, currentTrack?.favorite == true)
        dockFavorite.contentDescription = if (currentTrack?.favorite == true) "Remove ${currentTrack.title} from favorites" else "Add ${currentTrack?.title ?: "track"} to favorites"
        val canPlay = item != null
        AndroidUi.setIcon(dockPlay, if (player?.isPlaying == true) R.drawable.ic_pause else R.drawable.ic_play, if (canPlay) AndroidUi.ACCENT else AndroidUi.BORDER)
        dockPlay.isEnabled = canPlay
        dockPlay.contentDescription = if (player?.isPlaying == true) "Pause" else "Play"
        dockNext.isEnabled = player?.hasNextMediaItem() == true
        AndroidUi.setIcon(dockNext, R.drawable.ic_next, if (dockNext.isEnabled) AndroidUi.PRIMARY_TEXT else AndroidUi.BORDER)
        val duration = player?.duration?.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val position = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
        dockProgress.progress = if (duration > 0) ((position * 1000L) / duration).toInt().coerceIn(0, 1000) else 0
        updateNowPlaying(player ?: return)
    }

    private fun currentTimeLabel(progress: Int): String {
        val duration = controller?.duration?.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val position = duration * progress.coerceIn(0, 1000) / 1000L
        return "${AndroidUi.duration(position / 1000L)} / ${AndroidUi.duration(duration / 1000L)}"
    }

    private fun showSmartShuffle() {
        if (visibleTracks.isEmpty()) { status.text = "No playable tracks are available to shuffle."; return }
        val shuffled = IntelligentShuffle.order(
            visibleTracks,
            avoidSameArtist = offlineStore.avoidSameArtistOnShuffle(),
            favorFavorites = offlineStore.favorFavoritesOnShuffle(),
            discoverLessPlayed = offlineStore.discoverLessPlayedOnShuffle(),
            downRankSkipped = offlineStore.downRankSkippedOnShuffle(),
        )
        playTracks(shuffled, null, "Smart shuffle")
    }

    private fun connectController() {
        controller?.release()
        controller = null
        // Media3 defers the service unbind until the session release response (or
        // timeout). Bind with the application context so Activity recreation
        // cannot auto-unbind this connection before that deferred cleanup runs.
        val appContext = applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val player = try {
                future.get()
            } catch (_: Exception) {
                runOnUiThread { if (!isFinishing && !isDestroyed && controllerFuture === future) status.text = "Could not start the audio service." }
                return@addListener
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || controllerFuture !== future) {
                    player.release()
                    return@runOnUiThread
                }
                controller = player
                player.addListener(object : Player.Listener {
                    override fun onMediaMetadataChanged(metadata: androidx.media3.common.MediaMetadata) {
                        updatePlaybackDock()
                    }

                    override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                        updatePlaybackDock()
                        if (activeDestination in setOf("playlist_editor", "now_playing", "queue")) renderDestination(activeDestination)
                    }
                    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                        updatePlaybackDock()
                        if (activeDestination in setOf("queue", "now_playing")) renderDestination(activeDestination)
                    }
                    override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlaybackDock()
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        updatePlaybackDock()
                        if (activeDestination == "playlist_editor" && playbackState == Player.STATE_ENDED) renderDestination("playlist_editor")
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        status.text = "Playback failed (${error.errorCodeName}). Check the connection and try the song again."
                    }
                })
                updatePlaybackDock()
            }
        }, Executor { command -> Thread(command, "MediaControllerConnection").start() })
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
        }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private val Int.dp: Int get() = (this * resources.displayMetrics.density).toInt()

    private companion object {
        const val STATE_OFFLINE_MODE = "personal_music.offline_mode"
        const val STATE_ACTIVE_DESTINATION = "personal_music.active_destination"
        const val STATE_SELECTED_PLAYLIST_ID = "personal_music.selected_playlist_id"
        const val STATE_PLAYLIST_EDITOR_ID = "personal_music.playlist_editor_id"
        const val STATE_PLAYLIST_EDITOR_PANE = "personal_music.playlist_editor_pane"
        const val STATE_PLAYLIST_EDITOR_QUERY = "personal_music.playlist_editor_query"
        const val STATE_PLAYLIST_EDITOR_SELECTION = "personal_music.playlist_editor_selection"
        const val STATE_DOWNLOAD_SEARCH = "personal_music.download_search"
        const val STATE_DOWNLOAD_SELECTION = "personal_music.download_selection"
        const val STATE_LIBRARY_PAGE_LIMIT = "personal_music.library_page_limit"
        const val LIBRARY_PAGE_SIZE = 200
        val RESTORABLE_DESTINATIONS = setOf("home", "library", "playlists", "downloads", "account", "statistics", "search", "queue", "now_playing", "playlist_editor")
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(playbackTicker)
        recentSearchSaveRunnable?.let(uiHandler::removeCallbacks)
        controller?.release()
        super.onDestroy()
    }

    override fun onPause() {
        uiHandler.removeCallbacks(playbackTicker)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (appShellVisible) {
            uiHandler.removeCallbacks(playbackTicker)
            uiHandler.post(playbackTicker)
        }
    }
}
