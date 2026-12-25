package com.kevin.personalmusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.onElement
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.textAsString
import androidx.test.uiautomator.uiAutomator
import androidx.test.uiautomator.watcher.PermissionDialog
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import android.content.ComponentName
import android.content.Intent
import android.content.ContentValues
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.view.View
import android.view.ViewGroup
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityUiTest {
    @Test
    fun freshInstallShowsSecureServerSignInAndOfflineEntry() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

        onElement { textAsString() == "Connect to your music server" }
        onElement { textAsString() == "Use the private HTTPS address provided by your VPN." }
        onElement { textAsString() == "Connect and sign in" }
        onElement { textAsString() == "Open downloaded music offline" }.click()
        onElement { textAsString() == "No saved account is available for offline music." }
        onElement { textAsString() == "Connect and sign in" }
    }

    @Test
    fun offlineEntryShowsOnlyAHashVerifiedSyntheticLocalTrack() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }
        val previousCrossfadeDuration = CrossfadeSettingsStore.read(context)
        val previousNormalization = LoudnessNormalizationSettingsStore.read(context)
        val audioManager = context.getSystemService(android.media.AudioManager::class.java)
        val previousVolume = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)

        val account = "offline-ui-fixture"
        val audio = syntheticWav(durationSeconds = 120)
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        val track = Track("offline-fixture-track", "Offline fixture track", "Synthetic artist", "Test album", 120, "", hash, audio.size.toLong(), false)
        val remoteOnlyTrack = Track(
            "remote-only-fixture-track", "Remote only fixture track", "Synthetic artist", "Test album", 3, "",
            "f".repeat(64), 1_234L, false,
        )
        context.getSharedPreferences("device_state", android.content.Context.MODE_PRIVATE).edit().putString("account_id", account).commit()
        val store = OfflineStore(context)
        store.saveSnapshot(account, LibrarySnapshot(account, listOf(track, remoteOnlyTrack), emptyList()))
        File(context.filesDir, "offline-audio").apply { mkdirs() }.resolve(hash).writeBytes(audio)
        val reference = ContentValues().apply {
            put("account_id", account); put("track_id", track.id); put("sha256", hash); put("byte_size", audio.size.toLong())
            put("source_type", "manual"); put("source_id", track.id)
        }
        check(store.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
        store.close()

        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        checkNotNull(device.wait(Until.findObject(By.text("Connect to your music server")), 30_000L)) {
            "The app sign-in screen did not appear after launch"
        }
        onElement { textAsString() == "Connect to your music server" }
        onElement { textAsString() == "Open downloaded music offline" }.click()
        onElement { textAsString() == "Device storage" }
        onElement { textAsString() == "Downloaded tracks" }
        assertTrue("Offline Downloads must not list a server-only track", device.findObject(By.text("Remote only fixture track")) == null)

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val controllerFuture = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        val controller = controllerFuture.get(10, TimeUnit.SECONDS)
        val airplaneModeWasOn = device.executeShellCommand("settings get global airplane_mode_on").trim() == "1"
        try {
            // Device audio preferences intentionally survive app-state resets,
            // so give this toggle assertion a deterministic starting value.
            LoudnessNormalizationSettingsStore.write(context, false)
            if (!airplaneModeWasOn) device.executeShellCommand("cmd connectivity airplane-mode enable")
            assertEquals("The AVD should be offline during the local playback assertion", "1", device.executeShellCommand("settings get global airplane_mode_on").trim())
            onElement { contentDescription == "Play Offline fixture track by Synthetic artist" }.click()
            onElement { textAsString() == "Playing from Downloaded music" }
            var playingLocalFixture = false
            val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
            while (!playingLocalFixture && android.os.SystemClock.elapsedRealtime() < deadline) {
                instrumentation.runOnMainSync {
                    val item = controller.currentMediaItem
                    playingLocalFixture = controller.playbackState == Player.STATE_READY && controller.isPlaying &&
                        item?.mediaId == track.id && item.localConfiguration?.uri?.scheme == "file"
                }
                if (!playingLocalFixture) android.os.SystemClock.sleep(50)
            }
            assertTrue("Offline track should reach Media3 READY from its verified local file", playingLocalFixture)
            val miniPlayer = checkNotNull(device.wait(Until.findObject(By.desc("Mini player")), 5_000L)) {
                "Active playback did not keep the persistent mini-player visible."
            }
            val miniPlayerHeightDp = miniPlayer.visibleBounds.height() / context.resources.displayMetrics.density
            assertTrue("The mini-player should fit its compact two-row layout, observed ${miniPlayerHeightDp}dp", miniPlayerHeightDp <= 84f)
            assertTrue("The compact mini-player should retain its Next action", device.findObject(By.desc("Next")) != null)
            assertTrue("Could not capture QA compact offline mini-player", device.takeScreenshot(File(context.cacheDir, "qa-mini-player-offline.png")))
            instrumentation.runOnMainSync {
                assertEquals("Offline playback must queue only verified local files", 1, controller.mediaItemCount)
                assertEquals(track.id, controller.currentMediaItem?.mediaId)
                assertEquals("file", controller.currentMediaItem?.localConfiguration?.uri?.scheme)
            }
            onElement { contentDescription == "Open Now Playing: Offline fixture track" }.click()
            onElement { contentDescription == "Phone volume" }
            val volumeSlider = device.findObject(By.desc("Phone volume"))
            val sliderBounds = volumeSlider.visibleBounds
            val sliderPadding = (sliderBounds.width() * 0.04f).toInt()
            val targetX = sliderBounds.left + sliderPadding + ((sliderBounds.width() - 2 * sliderPadding) * 0.35f).toInt()
            device.swipe(sliderBounds.right - 8, sliderBounds.centerY(), targetX, sliderBounds.centerY(), 20)
            onElement { textAsString().orEmpty().startsWith("Phone volume · 3") }
            val streamMax = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val streamPercent = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / streamMax
            assertTrue("The slider should set the phone's media volume, was $streamPercent%", streamPercent in 28..42)
            val playerGain = floatArrayOf(-1f)
            instrumentation.runOnMainSync { playerGain[0] = controller.volume }
            assertEquals("The app must not apply a second volume of its own", 1f, playerGain[0], 0.001f)
            audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, streamMax, 0)
            onElement { textAsString() == "Phone volume · 100%" }
            onElement { contentDescription == "Equalizer & audio settings" }.click()
            onElement { textAsString() == "Crossfade" }
            val crossfadeSlider = device.findObject(By.desc("Crossfade duration"))
            val progressArguments = android.os.Bundle().apply {
                putFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 2f)
            }
            assertTrue("Crossfade duration slider should expose the accessible progress action", crossfadeSlider.accessibilityNodeInfo
                .performAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, progressArguments))
            val selectedCrossfade = CrossfadeSettingsStore.read(context)
            assertEquals("The audio settings screen should persist the selected crossfade", 2_000, selectedCrossfade)
            onElement { textAsString() == "2 sec" }
            onElement { textAsString() == "Normalize track loudness" }.click()
            assertTrue("The audio settings screen should persist the normalization toggle", LoudnessNormalizationSettingsStore.read(context))
            onElement { textAsString() == "Back to Now Playing" }.click()
            assertTrue("Could not capture QA Now Playing preview", device.takeScreenshot(File(context.cacheDir, "qa-now-playing-volume.png")))
        } finally {
            instrumentation.runOnMainSync {
                CrossfadeSettingsStore.write(context, previousCrossfadeDuration)
                LoudnessNormalizationSettingsStore.write(context, previousNormalization)
                audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, previousVolume, 0)
                runCatching { controller.pause(); controller.clearMediaItems() }
                MediaController.releaseFuture(controllerFuture)
            }
            context.stopService(Intent(context, PlaybackService::class.java))
            if (!airplaneModeWasOn) device.executeShellCommand("cmd connectivity airplane-mode disable")
        }
    }

    @Test
    fun offlineShellNavigatesHomeLibraryPlaylistsAndDownloads() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }

        val account = "offline-shell-ui-fixture"
        val audio = syntheticWav()
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        val track = Track("offline-shell-track", "Offline shell fixture", "Synthetic artist", "Test album", 2, "", hash, audio.size.toLong(), false)
        val playlist = MusicPlaylist("offline-shell-playlist", "Offline shell playlist", listOf(track.id), "manual")
        context.getSharedPreferences("device_state", android.content.Context.MODE_PRIVATE)
            .edit().putString("account_id", account).commit()
        val store = OfflineStore(context)
        store.saveSnapshot(account, LibrarySnapshot(account, listOf(track), listOf(playlist)))
        File(context.filesDir, "offline-audio").apply { mkdirs() }.resolve(hash).writeBytes(audio)
        val reference = ContentValues().apply {
            put("account_id", account); put("track_id", track.id); put("sha256", hash); put("byte_size", audio.size.toLong())
            put("source_type", "manual"); put("source_id", track.id)
        }
        check(store.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
        store.close()

        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        checkNotNull(device.wait(Until.findObject(By.text("Connect to your music server")), 30_000L)) {
            "The app sign-in screen did not appear after launch"
        }
        onElement { textAsString() == "Connect to your music server" }
        onElement { textAsString() == "Open downloaded music offline" }.click()
        onElement { textAsString() == "Downloaded tracks" }
        onElement { contentDescription == "Play Offline shell fixture by Synthetic artist" }

        onElement { contentDescription == "Home" }.click()
        onElement { textAsString() == "Home" }
        assertInteractiveControlsAreNamed("Home")
        onElement { textAsString() == "1 track · 0 favorites · 1 playlist" }
        onElement { contentDescription == "View all in Recently added" }
        assertFalse("Quick access should hide an empty Favorites collection", device.findObject(By.desc("Open Rediscover your favorites, 0 tracks")) != null)
        assertFalse("Home should hide empty Favorites sections", device.findObject(By.text("Rediscover your favorites")) != null)
        assertFalse("Home layout customization should live in Account settings", device.findObject(By.text("Customize Home")) != null)
        val quickPlayActions = device.findObjects(By.descStartsWith("Play all in ")) + device.findObjects(By.desc("Play Offline shell playlist"))
        assertTrue("Home should retain populated quick access and playlist playback", quickPlayActions.size >= 2)
        assertTrue("Visible Home collections must have playable tracks", quickPlayActions.all { it.isEnabled })
        assertTrue("Could not capture QA Home preview", device.takeScreenshot(File(context.cacheDir, "qa-home-preview.png")))
        onElement { contentDescription == "Library" }.click()
        onElement { textAsString() == "Library" }
        assertInteractiveControlsAreNamed("Library")
        onElement { contentDescription == "Play Offline shell fixture by Synthetic artist" }
        onElement { contentDescription == "Playlists" }.click()
        onElement { textAsString() == "Playlists" }
        assertInteractiveControlsAreNamed("Playlists")
        onElement { contentDescription == "Open Offline shell playlist" }.click()
        assertInteractiveControlsAreNamed("Playlist detail")
        onElement { contentDescription == "Play Offline shell fixture by Synthetic artist" }
        onElement { contentDescription == "Downloads" }.click()
        onElement { textAsString() == "Downloaded tracks" }
        assertInteractiveControlsAreNamed("Downloads")
        onElement { contentDescription == "Play Offline shell fixture by Synthetic artist" }
        var accountX = 0
        var accountY = 0
        var accountTop = 0
        var statusBarBottom = 0
        var activeDestination = ""
        val accountScreenText = mutableListOf<String>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val appRoot = MainActivity::class.java.getDeclaredField("appRoot").apply { isAccessible = true }.get(activity) as LinearLayout
            val toolbar = appRoot.getChildAt(0) as LinearLayout
            val accountButton = (0 until toolbar.childCount).map(toolbar::getChildAt)
                .filterIsInstance<android.widget.TextView>().single { it.contentDescription == "Open account settings" }
            val location = IntArray(2)
            accountButton.getLocationOnScreen(location)
            accountTop = location[1]
            accountX = location[0] + accountButton.width / 2
            accountY = location[1] + accountButton.height / 2
            statusBarBottom = activity.window.decorView.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0
            assertTrue("Account action should be shown and clickable", accountButton.isShown && accountButton.isClickable)
            activeDestination = MainActivity::class.java.getDeclaredField("activeDestination").apply { isAccessible = true }.get(activity) as String
        }
        assertTrue("Account action overlaps the system status bar ($accountTop < $statusBarBottom)", accountTop >= statusBarBottom)
        device.click(accountX, accountY)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val appPage = MainActivity::class.java.getDeclaredField("appPage").apply { isAccessible = true }.get(activity) as ViewGroup
            fun collectText(view: View) {
                if (view is android.widget.TextView) accountScreenText += view.text.toString()
                if (view is ViewGroup) for (index in 0 until view.childCount) collectText(view.getChildAt(index))
            }
            collectText(appPage)
            activeDestination = MainActivity::class.java.getDeclaredField("activeDestination").apply { isAccessible = true }.get(activity) as String
        }
        assertEquals("account", activeDestination)
        assertTrue("Account screen should show its offline storage state: $accountScreenText", accountScreenText.contains("Storage usage unavailable offline"))

        // Supply a synthetic server summary to exercise the connected account UI
        // without using the owner's server, account, or music library.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            fun setField(name: String, value: Any) {
                MainActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.set(activity, value)
            }
            setField("offlineMode", false)
            setField("accountId", account)
            setField("storageUsage", StorageUsageSnapshot(2L * 1024 * 1024, 5L * 1024 * 1024, 3L * 1024 * 1024))
            setField("storageUsageAccountId", account)
            val api = MainActivity::class.java.getDeclaredField("api").apply { isAccessible = true }.get(activity) as ServerApi
            setField("storageUsageServerUrl", api.serverUrl())
            setField("storageUsageLoadingFor", account)
        }
        onElement { contentDescription == "Open account settings" }.click()
        onElement { textAsString() == "2 MB of 5 MB · 3 MB remaining" }
        assertInteractiveControlsAreNamed("Account")
        val connectedAccountText = mutableListOf<String>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val appPage = MainActivity::class.java.getDeclaredField("appPage").apply { isAccessible = true }.get(activity) as ViewGroup
            fun collectText(view: View) {
                if (view is android.widget.TextView) connectedAccountText += view.text.toString()
                if (view is ViewGroup) for (index in 0 until view.childCount) collectText(view.getChildAt(index))
            }
            collectText(appPage)
        }
        assertTrue("Regular account UI must not expose administrator storage metrics: $connectedAccountText", connectedAccountText.none { it.contains("Managed music on server") || it.contains("other-account") })
    }

    @Test
    fun offlineShellBrowsesPopulated120TrackLibraryWithOverlappingPlaylistsAndTags() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }

        val account = "offline-populated-ui-fixture"
        val audio = syntheticWav()
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        val tracks = (0 until 120).map { index ->
            Track(
                id = "populated-${index.toString().padStart(3, '0')}",
                title = "Synthetic Track ${index.toString().padStart(3, '0')}",
                artist = "Artist ${(index % 12).toString().padStart(2, '0')}",
                album = "Album ${(index % 20).toString().padStart(2, '0')}",
                durationSeconds = 150L + index % 210,
                artworkUrl = "",
                contentSha256 = hash,
                byteSize = audio.size.toLong(),
                favorite = index % 4 == 0,
                playCount = index % 17,
                skipCount = index % 5,
                lastPlayedAt = if (index % 3 == 0) "2026-12-10T12:00:00Z" else "",
                tags = listOf("tag-${index % 4}", if (index % 2 == 0) "evening" else "upbeat"),
            )
        }
        val firstPlaylist = MusicPlaylist("populated-roadtrip", "Road trip mix", tracks.take(80).map { it.id }, "manual")
        val secondPlaylist = MusicPlaylist("populated-focus", "Focus mix", tracks.drop(40).map { it.id }, "manual")
        context.getSharedPreferences("device_state", android.content.Context.MODE_PRIVATE)
            .edit().putString("account_id", account).commit()
        val store = OfflineStore(context)
        store.saveSnapshot(account, LibrarySnapshot(account, tracks, listOf(firstPlaylist, secondPlaylist)))
        File(context.filesDir, "offline-audio").apply { mkdirs() }.resolve(hash).writeBytes(audio)
        tracks.forEachIndexed { index, track ->
            val sources = buildList {
                if (index < 20) add("manual" to track.id)
                if (index < 80) add("playlist" to firstPlaylist.id)
                if (index >= 40) add("playlist" to secondPlaylist.id)
            }
            sources.forEach { (sourceType, sourceId) ->
                val reference = ContentValues().apply {
                    put("account_id", account); put("track_id", track.id); put("sha256", hash); put("byte_size", audio.size.toLong())
                    put("source_type", sourceType); put("source_id", sourceId)
                }
                check(store.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
            }
        }
        store.close()
        assertEquals("Exact duplicate fixture audio should occupy one offline blob", 1,
            File(context.filesDir, "offline-audio").listFiles()?.count { it.name.matches(Regex("[0-9a-f]{64}")) })

        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        onElement { textAsString() == "Connect to your music server" }
        onElement { textAsString() == "Open downloaded music offline" }.click()
        onElement { textAsString() == "Downloaded tracks" }
        onElement { contentDescription == "Home" }.click()
        onElement { textAsString() == "120 tracks · 30 favorites · 2 playlists" }

        onElement { contentDescription == "Search tracks, artists, albums and playlists" }.click()
        val globalSearch = checkNotNull(device.findObjects(By.clazz(EditText::class.java)).singleOrNull()) {
            "Offline Global Search did not expose one search field."
        }
        globalSearch.text = "Synthetic Track 000"
        checkNotNull(device.wait(Until.findObject(By.desc("Play Synthetic Track 000 by Artist 00")), 5_000L)) {
            "Global Search could not find a cached offline track."
        }
        globalSearch.text = "Road trip mix"
        checkNotNull(device.wait(Until.findObject(By.textContains("Road trip mix · 80 tracks")), 5_000L)) {
            "Global Search could not find a cached offline playlist."
        }

        onElement { contentDescription == "Library" }.click()
        onElement { textAsString().orEmpty().startsWith("120 tracks ·") }
        assertTrue("Could not capture QA offline Library with collapsed filters", device.takeScreenshot(File(context.cacheDir, "qa-offline-library-compact.png")))
        onElement { contentDescription == "Open library filters" }.click()
        checkNotNull(device.findObject(By.text("Advanced rules"))) { "Advanced rules should remain available inside the on-demand filters panel." }
        assertTrue("Could not capture QA offline Library filters panel", device.takeScreenshot(File(context.cacheDir, "qa-offline-library-filters.png")))
        checkNotNull(device.findObjects(By.clazz(android.widget.Button::class.java)).firstOrNull {
            it.text?.toString()?.equals("Close", ignoreCase = true) == true
        }) { "The on-demand filters panel did not expose a close action." }.click()
        onElement { textAsString() == "Tags" }.click()
        onElement { contentDescription == "Browse tag-0" }
        onElement { contentDescription == "Browse tag-0" }.click()
        onElement { contentDescription == "Play Synthetic Track 000 by Artist 00" }
        assertTrue("Could not capture QA offline tag detail", device.takeScreenshot(File(context.cacheDir, "qa-offline-tag-detail.png")))
        onElement { textAsString() == "Back to Tags" }.click()
        onElement { textAsString() == "Artists" }.click()
        onElement { contentDescription == "Browse Artist 00" }.click()
        onElement { contentDescription == "Play Synthetic Track 000 by Artist 00" }
        assertTrue("Could not capture QA offline artist detail", device.takeScreenshot(File(context.cacheDir, "qa-offline-artist-detail.png")))

        onElement { textAsString() == "Back to Artists" }.click()
        onElement { textAsString() == "Albums" }.click()
        assertTrue("Could not capture QA offline Albums groups", device.takeScreenshot(File(context.cacheDir, "qa-offline-albums.png")))
        checkNotNull(device.wait(Until.findObject(By.descStartsWith("Browse Album 00")), 5_000L)) {
            "Offline Albums did not show an Album 00 group. Visible text: " +
                device.findObjects(By.clazz(android.widget.TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
        }.click()
        onElement { contentDescription == "Play Synthetic Track 000 by Artist 00" }
        assertTrue("Could not capture QA offline album detail", device.takeScreenshot(File(context.cacheDir, "qa-offline-album-detail.png")))
        onElement { textAsString() == "Back to Albums" }.click()
        onElement { textAsString() == "Tracks" }.click()
        onElement { contentDescription == "Open library filters" }.click()
        onElement { textAsString() == "Favorites" }.click()
        onElement { contentDescription == "Play Synthetic Track 000 by Artist 00" }
        assertTrue("Could not capture QA offline Favorites", device.takeScreenshot(File(context.cacheDir, "qa-offline-favorites.png")))
        onElement { contentDescription == "Open library filters, 1 active" }.click()
        onElement { textAsString() == "All" }.click()

        // Confirm the long library remains reachable at its end instead of only
        // rendering the first viewport of the populated list.
        val lastTrack = By.desc("Play Synthetic Track 119 by Artist 11")
        var reachedLastTrack = device.findObject(lastTrack) != null
        repeat(16) {
            if (!reachedLastTrack) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5, device.displayWidth / 2, device.displayHeight / 4, 24)
                reachedLastTrack = device.findObject(lastTrack) != null
            }
        }
        assertTrue("The last of 120 synthetic offline tracks should be reachable by scrolling", reachedLastTrack)

        // A completed individual download refreshes verified offline
        // availability and redraws the current library. Keep the same list
        // position so the user can continue downloading nearby tracks.
        val scrollBeforeRefresh = IntArray(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val page = MainActivity::class.java.getDeclaredField("appPage").apply { isAccessible = true }.get(activity) as ViewGroup
            scrollBeforeRefresh[0] = (page.getChildAt(0) as ScrollView).scrollY
            MainActivity::class.java.getDeclaredMethod("refreshOfflineAvailability", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(activity, true)
        }
        assertTrue("The fixture should be scrolled before the download-completion refresh", scrollBeforeRefresh[0] > 0)
        var refreshFinished = false
        val refreshDeadline = android.os.SystemClock.elapsedRealtime() + 10_000
        while (!refreshFinished && android.os.SystemClock.elapsedRealtime() < refreshDeadline) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                val ready = MainActivity::class.java.getDeclaredField("offlineAvailabilityReady").apply { isAccessible = true }.getBoolean(activity)
                val loading = MainActivity::class.java.getDeclaredField("offlineAvailabilityLoading").apply { isAccessible = true }.getBoolean(activity)
                refreshFinished = ready && !loading
            }
            if (!refreshFinished) android.os.SystemClock.sleep(50)
        }
        assertTrue("Offline-availability refresh should finish", refreshFinished)
        val scrollAfterRefresh = IntArray(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val page = MainActivity::class.java.getDeclaredField("appPage").apply { isAccessible = true }.get(activity) as ViewGroup
            scrollAfterRefresh[0] = (page.getChildAt(0) as ScrollView).scrollY
        }
        assertTrue(
            "Library scroll position should survive completed-download refresh (before=${scrollBeforeRefresh[0]}, after=${scrollAfterRefresh[0]})",
            scrollAfterRefresh[0] >= scrollBeforeRefresh[0] - 32,
        )
        onElement { contentDescription == "Play Synthetic Track 119 by Artist 11" }

        onElement { contentDescription == "Playlists" }.click()
        onElement { contentDescription == "Open Road trip mix" }
        onElement { contentDescription == "Open Focus mix" }
        onElement { contentDescription == "Open Road trip mix" }.click()
        onElement { textAsString().orEmpty().startsWith("80 tracks ·") }
    }

    @Test
    fun largeLibraryRendersInBoundedPagesAndKeepsFullMatchingCount() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }

        val account = "offline-library-stress-fixture"
        val tracks = (0 until 10_000).map { index ->
            Track(
                id = "stress-${index.toString().padStart(5, '0')}",
                title = "Stress Track ${index.toString().padStart(5, '0')}",
                artist = "Stress Artist ${index % 100}",
                album = "Stress Album ${index % 500}",
                durationSeconds = 180,
                artworkUrl = "",
                contentSha256 = "",
                byteSize = 0,
                favorite = index % 4 == 0,
            )
        }
        val snapshot = LibrarySnapshot(account, tracks, emptyList())
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        onElement { textAsString() == "Connect to your music server" }

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val oneThousandSnapshot = LibrarySnapshot(account, tracks.take(1_000), emptyList())
        val oneThousandRenderMs = LongArray(1)
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val started = android.os.SystemClock.elapsedRealtime()
            MainActivity::class.java.getDeclaredMethod("showLibrary", LibrarySnapshot::class.java, Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(activity, oneThousandSnapshot, false)
            MainActivity::class.java.getDeclaredMethod("showDestination", String::class.java)
                .apply { isAccessible = true }.invoke(activity, "library")
            oneThousandRenderMs[0] = android.os.SystemClock.elapsedRealtime() - started
            val rows = MainActivity::class.java.getDeclaredField("songs").apply { isAccessible = true }.get(activity) as LinearLayout
            assertEquals("1,000 tracks should render one bounded page plus continuation", 201, rows.childCount)
        }
        val thousandQueryAndSelectMs = LongArray(2)
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val query = MainActivity::class.java.getDeclaredField("searchInput").apply { isAccessible = true }.get(activity) as android.widget.EditText
            val started = android.os.SystemClock.elapsedRealtime()
            query.setText("Stress")
            thousandQueryAndSelectMs[0] = android.os.SystemClock.elapsedRealtime() - started
            val visibleTracks = MainActivity::class.java.getDeclaredField("visibleTracks").apply { isAccessible = true }.get(activity) as List<*>
            assertEquals("Local search should operate on all matching 1,000 tracks", 1_000, visibleTracks.size)
            val selectStarted = android.os.SystemClock.elapsedRealtime()
            MainActivity::class.java.getDeclaredMethod("selectVisibleTracks").apply { isAccessible = true }.invoke(activity)
            thousandQueryAndSelectMs[1] = android.os.SystemClock.elapsedRealtime() - selectStarted
            val selection = MainActivity::class.java.getDeclaredField("selectedTrackIds").apply { isAccessible = true }.get(activity) as Set<*>
            assertEquals("Select visible must select every matching row, including those beyond the rendered page", 1_000, selection.size)
        }

        val renderStarted = android.os.SystemClock.elapsedRealtime()
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            MainActivity::class.java.getDeclaredMethod("showLibrary", LibrarySnapshot::class.java, Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(activity, snapshot, false)
            MainActivity::class.java.getDeclaredMethod("showDestination", String::class.java)
                .apply { isAccessible = true }.invoke(activity, "library")
        }
        val initialRowsSummaryAndRenderMs = arrayOfNulls<Any>(3)
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val rows = MainActivity::class.java.getDeclaredField("songs").apply { isAccessible = true }.get(activity) as LinearLayout
            val summary = MainActivity::class.java.getDeclaredField("librarySummary").apply { isAccessible = true }.get(activity) as android.widget.TextView
            val visibleTracks = MainActivity::class.java.getDeclaredField("visibleTracks").apply { isAccessible = true }.get(activity) as List<*>
            initialRowsSummaryAndRenderMs[0] = rows.childCount
            initialRowsSummaryAndRenderMs[1] = summary.text.toString()
            initialRowsSummaryAndRenderMs[2] = android.os.SystemClock.elapsedRealtime() - renderStarted
            assertEquals("All matching tracks remain available to playback and bulk actions", 10_000, visibleTracks.size)
        }
        assertEquals("Only one bounded page and its Load more action should become row views", 201, initialRowsSummaryAndRenderMs[0])
        assertTrue("Library summary should retain the full matching count", (initialRowsSummaryAndRenderMs[1] as String).startsWith(CountLabels.tracks(10_000)))
        assertTrue("10,000-track initial Library render should complete without constructing every row (${initialRowsSummaryAndRenderMs[2]}ms)", (initialRowsSummaryAndRenderMs[2] as Long) < 10_000L)

        val tenThousandQueryAndSelectMs = LongArray(1)
        val scrollAndSelectMs = LongArray(1)
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val query = MainActivity::class.java.getDeclaredField("searchInput").apply { isAccessible = true }.get(activity) as android.widget.EditText
            val queryStarted = android.os.SystemClock.elapsedRealtime()
            query.setText("Stress Track 09999")
            val visibleAfterQuery = MainActivity::class.java.getDeclaredField("visibleTracks").apply { isAccessible = true }.get(activity) as List<*>
            assertEquals("Search should filter the 10,000-track source correctly", 1, visibleAfterQuery.size)
            query.setText("")
            val scroll = activity.findViewById<View>(android.R.id.content).let { root ->
                fun find(view: View): ScrollView? {
                    if (view is ScrollView) return view
                    if (view is ViewGroup) for (index in 0 until view.childCount) find(view.getChildAt(index))?.let { return it }
                    return null
                }
                find(root) ?: error("Library scroll container missing")
            }
            scroll.scrollTo(0, scroll.getChildAt(0).height)
            scrollAndSelectMs[0] = android.os.SystemClock.elapsedRealtime() - queryStarted
            val rows = MainActivity::class.java.getDeclaredField("songs").apply { isAccessible = true }.get(activity) as LinearLayout
            assertEquals("Scrolling should not eagerly create all 10,000 rows", 201, rows.childCount)
            val selectStarted = android.os.SystemClock.elapsedRealtime()
            MainActivity::class.java.getDeclaredMethod("selectVisibleTracks").apply { isAccessible = true }.invoke(activity)
            tenThousandQueryAndSelectMs[0] = android.os.SystemClock.elapsedRealtime() - selectStarted
            val selected = MainActivity::class.java.getDeclaredField("selectedTrackIds").apply { isAccessible = true }.get(activity) as Set<*>
            assertEquals("Select all must cover all 10,000 matching tracks, not only the current page", 10_000, selected.size)
        }
        android.util.Log.i("V2_G04", "Android emulator timings: 1k initial=${oneThousandRenderMs[0]}ms, 1k query=${thousandQueryAndSelectMs[0]}ms, 1k select=${thousandQueryAndSelectMs[1]}ms, 10k initial=${initialRowsSummaryAndRenderMs[2]}ms, 10k query+scroll=${scrollAndSelectMs[0]}ms, 10k select=${tenThousandQueryAndSelectMs[0]}ms")

        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single() as MainActivity
            val rows = MainActivity::class.java.getDeclaredField("songs").apply { isAccessible = true }.get(activity) as LinearLayout
            val loadMore = rows.getChildAt(rows.childCount - 1)
            check(loadMore.contentDescription.toString().startsWith("Load the next 200 tracks"))
            loadMore.performClick()
        }
        val loadedRows = IntArray(1)
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val rows = MainActivity::class.java.getDeclaredField("songs").apply { isAccessible = true }.get(activity) as LinearLayout
            loadedRows[0] = rows.childCount
        }
        assertEquals("Loading another page should add only the next 200 rows plus its continuation action", 401, loadedRows[0])
        val summaryAfterNextPage = arrayOfNulls<String>(1)
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val summary = MainActivity::class.java.getDeclaredField("librarySummary").apply { isAccessible = true }.get(activity) as android.widget.TextView
            summaryAfterNextPage[0] = summary.text.toString()
        }
        assertTrue("Loading more rows must not change the full matching count", summaryAfterNextPage[0].orEmpty().startsWith(CountLabels.tracks(10_000)))
    }

    @Test
    fun offlineShellRemainsReachableWithLargeSystemFont() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }

        val account = "offline-font-scale-fixture"
        val audio = syntheticWav()
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        val track = Track("offline-font-track", "Offline font fixture", "Synthetic artist", "Test album", 2, "", hash, audio.size.toLong(), false)
        context.getSharedPreferences("device_state", android.content.Context.MODE_PRIVATE).edit().putString("account_id", account).commit()
        val store = OfflineStore(context)
        store.saveSnapshot(account, LibrarySnapshot(account, listOf(track), emptyList()))
        File(context.filesDir, "offline-audio").apply { mkdirs() }.resolve(hash).writeBytes(audio)
        val reference = ContentValues().apply {
            put("account_id", account); put("track_id", track.id); put("sha256", hash); put("byte_size", audio.size.toLong())
            put("source_type", "manual"); put("source_id", track.id)
        }
        check(store.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
        store.close()

        val originalScale = device.executeShellCommand("settings get system font_scale").trim().toFloatOrNull() ?: 1f
        try {
            startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            onElement { textAsString() == "Connect to your music server" }
            onElement { textAsString() == "Open downloaded music offline" }.click()
            checkNotNull(device.wait(Until.findObject(By.text("Downloaded tracks")), 20_000L)) {
                "Offline Downloads did not finish rendering after entry. Visible text: " +
                    device.findObjects(By.pkg(context.packageName)).mapNotNull { it.text }.joinToString(" | ")
            }

            device.executeShellCommand("settings put system font_scale 1.3")
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
            var appliedScale = 1f
            while (appliedScale < 1.25f && android.os.SystemClock.elapsedRealtime() < deadline) {
                instrumentation.runOnMainSync {
                    val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MainActivity>().singleOrNull()
                    appliedScale = activity?.resources?.configuration?.fontScale ?: 1f
                }
                if (appliedScale < 1.25f) android.os.SystemClock.sleep(100)
            }
            assertTrue("The emulator should apply the requested larger system font, got $appliedScale", appliedScale >= 1.25f)

            val offlineDownloadsRestored = device.wait(Until.findObject(By.text("Downloaded tracks")), 5_000L)
            val foregroundText = device.findObjects(By.pkg(context.packageName)).mapNotNull { it.text }.joinToString(" | ")
            assertTrue("Offline Downloads should remain open after font-scale recreation; foreground text: $foregroundText", offlineDownloadsRestored != null)
            listOf("Home", "Library", "Playlists", "Downloads").forEach { destination ->
                onElement { contentDescription == destination }.click()
                onElement { textAsString() == destination }
            }
            onElement { contentDescription == "Open account settings" }.click()
            onElement { textAsString() == "Account & connection" }
            device.setOrientationLeft()
            onElement { textAsString() == "Account & connection" }
            val safeArea = IntArray(4)
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                val root = MainActivity::class.java.getDeclaredField("appRoot").apply { isAccessible = true }.get(activity) as LinearLayout
                val toolbar = root.getChildAt(0) as LinearLayout
                val accountButton = (0 until toolbar.childCount).map(toolbar::getChildAt)
                    .filterIsInstance<android.widget.TextView>().single { it.contentDescription == "Open account settings" }
                val location = IntArray(2)
                accountButton.getLocationOnScreen(location)
                val insets = activity.window.decorView.rootWindowInsets
                safeArea[0] = location[1]
                safeArea[1] = location[1] + accountButton.height
                safeArea[2] = insets?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0
                safeArea[3] = activity.resources.displayMetrics.heightPixels - (insets?.getInsets(android.view.WindowInsets.Type.navigationBars())?.bottom ?: 0)
                assertTrue("Account navigation should remain visible and clickable", accountButton.isShown && accountButton.isClickable)
            }
            assertTrue("Toolbar action should not overlap the status bar: ${safeArea.contentToString()}", safeArea[0] >= safeArea[2])
            assertTrue("Toolbar action should remain above the bottom system navigation area: ${safeArea.contentToString()}", safeArea[1] < safeArea[3])
        } finally {
            device.setOrientationNatural()
            device.executeShellCommand("settings put system font_scale $originalScale")
        }
    }

    @Test
    fun playlistBuilderShowsResponsivePanesAndRestoresDraftAcrossOrientation() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }

        val account = "offline-responsive-builder-fixture"
        val audio = syntheticWav()
        val hash = MessageDigest.getInstance("SHA-256").digest(audio).joinToString("") { "%02x".format(it) }
        val playlistTrack = Track("builder-in-playlist", "Builder playlist song", "Synthetic artist", "Test album", 2, "", hash, audio.size.toLong(), false)
        val availableTrack = Track("builder-available", "Builder available song", "Synthetic artist", "Test album", 2, "", hash, audio.size.toLong(), false)
        val playlist = MusicPlaylist("responsive-builder-playlist", "Responsive builder", listOf(playlistTrack.id), "manual")
        context.getSharedPreferences("device_state", android.content.Context.MODE_PRIVATE).edit().putString("account_id", account).commit()
        val store = OfflineStore(context)
        store.saveSnapshot(account, LibrarySnapshot(account, listOf(playlistTrack, availableTrack), listOf(playlist)))
        File(context.filesDir, "offline-audio").apply { mkdirs() }.resolve(hash).writeBytes(audio)
        listOf(playlistTrack, availableTrack).forEach { track ->
            val reference = ContentValues().apply {
                put("account_id", account); put("track_id", track.id); put("sha256", hash); put("byte_size", audio.size.toLong())
                put("source_type", "manual"); put("source_id", track.id)
            }
            check(store.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
        }
        store.close()

        try {
            startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            onElement { textAsString() == "Connect to your music server" }
            onElement { textAsString() == "Open downloaded music offline" }.click()
            checkNotNull(device.wait(Until.findObject(By.text("Downloaded tracks")), 20_000L)) {
                "Offline Downloads did not finish rendering in the playlist-builder test. Visible text: " +
                    device.findObjects(By.pkg(context.packageName)).mapNotNull { it.text }.joinToString(" | ")
            }
            onElement { contentDescription == "Playlists" }.click()
            onElement { textAsString() == "Playlists" }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                MainActivity::class.java.getDeclaredMethod("openPlaylistEditor", MusicPlaylist::class.java).apply { isAccessible = true }
                    .invoke(activity, playlist)
            }
            onElement { textAsString() == "Available" }
            onElement { textAsString() == "Playlist · 1" }
            onElement { contentDescription == "Select Builder available song" }.click()
            onElement { textAsString() == "Add 1 selected" }
            device.findObject(By.desc("Search available music")).setText("available")
            onElement { textAsString() == "Builder available song" }

            device.setOrientationLeft()
            onElement { textAsString() == "Available tracks" }
            onElement { textAsString() == "Playlist tracks · 1" }
            onElement { textAsString() == "Builder playlist song" }
            onElement { textAsString() == "Builder available song" }
            assertActivityMediaControllerConnectsAfterRecreation()
            onElement { textAsString() == "Add 1 selected" }
            assertInteractiveControlsAreNamed("Landscape playlist builder")
            val paneCenters = IntArray(2)
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                val appRoot = MainActivity::class.java.getDeclaredField("appRoot").apply { isAccessible = true }.get(activity) as ViewGroup
                fun findLabel(view: View, label: String): View? {
                    if (view is android.widget.TextView && view.text.toString() == label) return view
                    if (view is ViewGroup) for (index in 0 until view.childCount) findLabel(view.getChildAt(index), label)?.let { return it }
                    return null
                }
                val available = checkNotNull(findLabel(appRoot, "Available tracks"))
                val current = checkNotNull(findLabel(appRoot, "Playlist tracks · 1"))
                val location = IntArray(2)
                available.getLocationOnScreen(location)
                paneCenters[0] = location[0] + available.width / 2
                current.getLocationOnScreen(location)
                paneCenters[1] = location[0] + current.width / 2
            }
            assertTrue("Landscape builder panes should appear side by side: ${paneCenters.contentToString()}", paneCenters[0] < paneCenters[1])

            device.setOrientationNatural()
            onElement { textAsString() == "Available" }
            onElement { textAsString() == "Playlist · 1" }
            onElement { textAsString() == "Add 1 selected" }
            assertActivityMediaControllerConnectsAfterRecreation()
            assertEquals("available", playlistEditorPaneForTest())
            assertEquals("available", device.findObject(By.desc("Search available music")).text)
        } finally {
            device.setOrientationNatural()
        }
    }

    private fun playlistEditorPaneForTest(): String {
        val value = arrayOf("")
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            value[0] = MainActivity::class.java.getDeclaredField("playlistEditorPane").apply { isAccessible = true }.get(activity) as String
        }
        return value[0]
    }

    private fun assertActivityMediaControllerConnectsAfterRecreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
        var connected = false
        while (!connected && android.os.SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().singleOrNull()
                val controller = activity?.let {
                    MainActivity::class.java.getDeclaredField("controller").apply { isAccessible = true }.get(it) as? MediaController
                }
                connected = controller?.isConnected == true
            }
            if (!connected) android.os.SystemClock.sleep(50)
        }
        assertTrue("The recreated Activity should reconnect to its MediaSession", connected)
    }

    private fun syntheticWav(durationSeconds: Int = 2): ByteArray {
        val rate = 16_000
        val samples = rate * durationSeconds
        val dataBytes = samples * 2
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII)); buffer.putInt(36 + dataBytes)
        buffer.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)); buffer.putInt(16); buffer.putShort(1); buffer.putShort(1)
        buffer.putInt(rate); buffer.putInt(rate * 2); buffer.putShort(2); buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII)); buffer.putInt(dataBytes)
        repeat(samples) { index -> buffer.putShort((kotlin.math.sin(2.0 * Math.PI * 440 * index / rate) * Short.MAX_VALUE * 0.15).toInt().toShort()) }
        return buffer.array()
    }

    private fun assertInteractiveControlsAreNamed(destination: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val unnamed = mutableListOf<String>()
        instrumentation.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            val root = MainActivity::class.java.getDeclaredField("appRoot").apply { isAccessible = true }.get(activity) as ViewGroup
            fun inspect(view: View) {
                val actionable = view.isClickable || view.isLongClickable || view is android.widget.SeekBar
                if (view.isShown && view.visibility == View.VISIBLE && actionable) {
                    val text = (view as? android.widget.TextView)?.text?.toString()?.trim().orEmpty()
                    val description = view.contentDescription?.toString()?.trim().orEmpty()
                    val hint = (view as? android.widget.EditText)?.hint?.toString()?.trim().orEmpty()
                    if (text.isEmpty() && description.isEmpty() && hint.isEmpty()) {
                        unnamed += "${view.javaClass.simpleName} clickable=${view.isClickable} focusable=${view.isFocusable}"
                    }
                }
                if (view is ViewGroup) for (index in 0 until view.childCount) inspect(view.getChildAt(index))
            }
            inspect(root)
        }
        assertTrue("$destination exposes interactive views without an accessible name: $unnamed", unnamed.isEmpty())
    }

}
