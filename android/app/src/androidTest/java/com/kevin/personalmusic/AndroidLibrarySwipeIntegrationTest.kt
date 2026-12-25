package com.kevin.personalmusic

import android.content.Intent
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection

/** Verifies mobile Library actions, Download all and local/server data safety against a disposable HTTPS library. */
@RunWith(AndroidJUnit4::class)
class AndroidLibrarySwipeIntegrationTest {
    private val context by lazy { InstrumentationRegistry.getInstrumentation().targetContext }
    private var previousSocketFactory: javax.net.ssl.SSLSocketFactory? = null

    @Before
    fun requireIsolatedBackend() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Run with verify_fastapi_android_integration.ps1", args.getString("integrationBaseUrl").orEmpty().isNotBlank())
    }

    @After
    fun restoreSocketFactory() {
        previousSocketFactory?.let(HttpsURLConnection::setDefaultSSLSocketFactory)
        ServerApiProvider.useTestClientConfigurer(null)
    }

    @Test
    fun downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio() = uiAutomator {
        val args = InstrumentationRegistry.getArguments()
        val certificateDer = android.util.Base64.decode(args.getString("integrationCertificateBase64"), android.util.Base64.DEFAULT)
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certificateDer)) as java.security.cert.X509Certificate
        val trusted = HandshakeCertificates.Builder().addTrustedCertificate(certificate).build()
        previousSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        HttpsURLConnection.setDefaultSSLSocketFactory(trusted.sslSocketFactory())
        ServerApiProvider.useTestClientConfigurer { builder ->
            builder.sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager)
        }

        clearQaAppState(context)
        wakeAndUnlockUncredentialedDevice(context, device)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val fields = checkNotNull(device.wait(Until.findObjects(By.clazz(EditText::class.java)), 10_000L)) {
            "The app did not show its sign-in form."
        }
        assertEquals(3, fields.size)
        fields[0].text = args.getString("integrationBaseUrl").orEmpty()
        fields[1].text = args.getString("integrationUsername").orEmpty()
        fields[2].text = args.getString("integrationPassword").orEmpty()
        onElement { textAsString() == "Connect and sign in" }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Signed in · 1 track")), 10_000L)) {
            "The app did not load the synthetic track."
        }
        onElement { contentDescription == "Open account settings" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Customize Home")), 5_000L)) {
            "Home customization was not discoverable from Account settings."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Choose sections, change their order")), 10_000L)) {
            "The Account settings Home action did not open the saved layout editor."
        }
        onElement { contentDescription == "Library" }.click()

        val title = checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 10_000L)) {
            "The Library did not render the synthetic track."
        }
        assertNull("Compact rows should not repeat a full-size Play button", device.findObject(By.text("Play")))
        assertNull("Compact rows should not repeat a full-size More button", device.findObject(By.text("More")))
        assertNull("Compact rows should not repeat a full-size Download button", device.findObject(By.text("Download")))
        assertNotNull("Track actions should remain available through an accessible overflow", device.findObject(By.desc("More actions for AVD FastAPI fixture")))
        assertTrue("Could not capture QA compact Library row", device.takeScreenshot(File(context.cacheDir, "qa-library-compact-rows.png")))
        onElement { contentDescription == "Search tracks, artists, albums and playlists" }.click()
        val globalSearch = checkNotNull(device.wait(Until.findObjects(By.clazz(EditText::class.java)), 5_000L)?.singleOrNull()) {
            "Global Search did not show its search field."
        }
        globalSearch.text = "AVD FastAPI fixture"
        device.waitForIdle()
        Thread.sleep(800L)
        globalSearch.text = ""
        checkNotNull(device.wait(Until.findObject(By.text("AVD FastAPI fixture")), 5_000L)) {
            "The completed search was not saved to recent searches."
        }
        checkNotNull(device.findObject(By.text("AVD FastAPI fixture"))).click()
        assertEquals("Tapping a recent query should restore it", "AVD FastAPI fixture", globalSearch.text)
        globalSearch.text = "no matching synthetic query"
        device.waitForIdle()
        Thread.sleep(800L)
        globalSearch.text = ""
        checkNotNull(device.wait(Until.findObject(By.desc("Remove recent search AVD FastAPI fixture")), 5_000L)) {
            "Recent searches did not expose an individual clear action."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("no matching synthetic query")), 5_000L)) {
            "Removing one recent search should retain the other saved queries."
        }
        checkNotNull(device.findObject(By.text("Clear all"))).click()
        checkNotNull(device.wait(Until.findObject(By.text("Search your music")), 5_000L)) {
            "Clear all did not empty recent searches."
        }
        onElement { contentDescription == "Library" }.click()
        checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 5_000L)) {
            "Returning from Global Search did not restore the synthetic Library track."
        }
        onElement { textAsString() == "Artists" }.click()
        checkNotNull(device.wait(Until.findObject(By.descStartsWith("Browse ")), 5_000L)) {
            "The online Library did not render an artist collection."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Download 1 track from this view")), 5_000L)) {
            val state = arrayOf("unavailable")
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                val field = { name: String -> MainActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(activity) }
                val group = field("selectedLibraryGroup")
                val count = MainActivity::class.java.getDeclaredMethod("visibleLibraryTracks").apply { isAccessible = true }
                    .invoke(activity) as List<*>
                state[0] = "offlineMode=${field("offlineMode")}, libraryMode=${field("libraryMode")}, selectedGroup=$group, computedVisibleTracks=${count.size}"
            }
            "The artist detail did not provide a scoped bulk-download action (${state[0]}). Visible text: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download 1 track from current view?")), 5_000L)) {
            "The artist collection download did not identify its scoped preflight."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
            it.text?.equals("Cancel", ignoreCase = true) == true
        }) { "The artist collection download preflight did not expose Cancel." }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Add to playlists")), 5_000L)) {
            "The artist detail did not provide a collection-level playlist action."
        }
        assertTrue("Could not capture QA artist collection detail", device.takeScreenshot(File(context.cacheDir, "qa-artist-collection-detail.png")))
        device.findObject(By.text("Add to playlists")).click()
        checkNotNull(device.wait(Until.findObject(By.text("Add 1 track to playlists")), 5_000L)) {
            "The collection action did not scope playlist assignment to the group's tracks."
        }
        checkNotNull(device.findObject(By.text("Cancel"))) {
            "The collection playlist picker did not expose a cancel action."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Back to Artists")), 5_000L)) {
            "Cancelling collection playlist assignment did not restore the artist detail."
        }.click()
        onElement { textAsString() == "Tracks" }.click()
        checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 5_000L)) {
            "Returning to Tracks did not restore the synthetic Library row."
        }
        val libraryDownloadAll = checkNotNull(device.wait(Until.findObject(By.text("Download all songs · 1")), 5_000L)) {
            "The Library did not show the prominent Download all songs action near its summary."
        }
        libraryDownloadAll.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L)) {
            "The Library Download all action did not open the storage preflight."
        }
        checkNotNull(device.wait(Until.findObject(By.textContains("Selected: 1 track")), 5_000L)) {
            "The Library Download all preflight did not report its track count."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java))
            .firstOrNull { it.text?.equals("Cancel", ignoreCase = true) == true }) {
            "Could not find Cancel on the Library Download all preflight."
        }.click()
        checkNotNull(device.wait(Until.gone(By.textContains("Download all library tracks?")), 5_000L)) {
            "The Library Download all preflight did not close after cancellation."
        }
        checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 5_000L)) {
            "The Library row was not available after cancelling its preflight."
        }.longClick()
        checkNotNull(device.wait(Until.findObject(By.text("Actions")), 5_000L)) {
            "Long-press did not enter accessible Library selection mode."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Download selected")), 5_000L)) {
            "Selected-track actions did not expose a bulk download."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Download selected tracks?")), 5_000L)) {
            "Download selected did not use the safe download preflight."
        }
        checkNotNull(device.findObject(By.textContains("Selected: 1 track"))) {
            "Selected download preflight did not report its explicit scope."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java))
            .firstOrNull { it.text?.equals("Cancel", ignoreCase = true) == true }) {
            "Could not cancel the selected-track download preflight."
        }.click()
        checkNotNull(device.wait(Until.gone(By.text("Download selected tracks?")), 5_000L)) {
            "The selected-track download preflight did not close after cancellation."
        }
        checkNotNull(device.wait(Until.findObject(By.text("Done")), 5_000L)) {
            "Selection mode did not remain available after cancelling bulk download."
        }.click()
        onElement { contentDescription == "More actions for AVD FastAPI fixture" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Add to favorites")), 5_000L)) {
            "The context actions did not expose adding a favorite."
        }
        val contextSheetClose = checkNotNull(device.findObject(By.text("Close"))) {
            "The track context bottom sheet did not expose its dismissal control."
        }
        assertTrue("The track context actions should be bottom-aligned", contextSheetClose.visibleBounds.centerY() > device.displayHeight * 0.55f)
        assertTrue("Could not capture QA track context bottom sheet", device.takeScreenshot(File(context.cacheDir, "qa-track-actions-sheet.png")))
        device.findObject(By.text("Add to favorites")).click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Added AVD FastAPI fixture to favorites")), 5_000L)) {
            "The context action did not add the track to favorites."
        }
        val api = ServerApiProvider.create(context)
        var fixture = api.loadLibrary().tracks.single()
        assertTrue("The favorite must persist through the authenticated server API", fixture.favorite)

        onElement { contentDescription == "Open library filters" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Favorites")), 5_000L)) {
            "The on-demand Library filters did not offer Favorites."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("1 track · ")), 5_000L)) {
            "The Favorites collection did not show its count and known duration."
        }
        val favoritePlaylistAction = checkNotNull(device.findObject(By.text("Add to playlists"))) {
            "The Favorites collection did not expose a scoped playlist action."
        }
        assertTrue("Could not capture QA Favorites collection detail", device.takeScreenshot(File(context.cacheDir, "qa-favorites-collection-detail.png")))
        favoritePlaylistAction.click()
        checkNotNull(device.wait(Until.findObject(By.text("Add 1 track to playlists")), 5_000L)) {
            "The Favorites playlist action did not include its scoped track count."
        }
        checkNotNull(device.findObject(By.text("Cancel"))) { "The Favorites playlist picker did not expose Cancel." }.click()
        onElement { contentDescription == "Open library filters, 1 active" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("All")), 5_000L)) { "The filter reset did not offer All." }.click()

        onElement { contentDescription == "More actions for AVD FastAPI fixture" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Remove from favorites")), 5_000L)) {
            "The context actions did not expose the current favorite state."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Removed AVD FastAPI fixture from favorites")), 5_000L)) {
            "The context action did not remove the favorite."
        }
        fixture = api.loadLibrary().tracks.single()
        assertEquals("The favorite toggle should be reversible", false, fixture.favorite)

        val pickerExistingId = api.createManualPlaylist("AVD picker existing")
        api.addTrackToPlaylist(pickerExistingId, fixture.id)
        val pickerEmptyId = api.createManualPlaylist("AVD picker empty")
        val pickerLibrary = api.loadLibrary()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }.set(activity, pickerLibrary.playlists)
            MainActivity::class.java.getDeclaredMethod("renderDestination", String::class.java).apply { isAccessible = true }
                .invoke(activity, "library")
        }
        onElement { contentDescription == "More actions for AVD FastAPI fixture" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Add to playlist")), 5_000L)) {
            "The track context sheet did not expose playlist assignment."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.desc("Search writable playlists")), 5_000L)) {
            "Playlist assignment did not open its searchable picker."
        }
        assertTrue("Could not capture QA multi-playlist assignment picker", device.takeScreenshot(File(context.cacheDir, "qa-playlist-multiselect-picker.png")))
        checkNotNull(device.findObject(By.desc("AVD picker existing, All selected tracks already present"))) {
            "The picker did not disclose existing membership."
        }.click()
        checkNotNull(device.findObject(By.desc("AVD picker empty, No tracks already present"))) {
            "The picker did not show an empty manual playlist as an assignment target."
        }.click()
        checkNotNull(device.findObject(By.text("Create playlist"))) {
            "The picker did not allow creating a manual playlist in place."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Create manual playlist")), 5_000L)) {
            "The in-place playlist editor did not open."
        }
        var playlistNameEntered = false
        repeat(5) {
            if (!playlistNameEntered) {
                device.waitForIdle()
                val nameField = device.findObjects(By.clazz(EditText::class.java)).lastOrNull()
                if (nameField != null) {
                    try {
                        nameField.text = "AVD picker created"
                        playlistNameEntered = true
                    } catch (_: androidx.test.uiautomator.StaleObjectException) {
                        Thread.sleep(250L)
                    }
                }
            }
        }
        assertTrue("The in-place playlist editor did not accept a name", playlistNameEntered)
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
            it.text?.equals("Create", ignoreCase = true) == true
        }) {
            "The playlist name dialog did not expose Create. Visible buttons: " +
                device.findObjects(By.clazz(Button::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
        }.click()
        checkNotNull(device.wait(Until.findObject(By.descContains("AVD picker created, No tracks already present")), 10_000L)) {
            "The created playlist was not returned to the open multi-select picker."
        }
        checkNotNull(device.findObject(By.textContains("3 playlists selected"))) {
            "The picker did not retain both existing selections and the newly created target."
        }
        checkNotNull(device.findObject(By.text("Add to 3 playlists"))) {
            "The picker did not expose a single multi-target apply action."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Added 2 tracks to 2 playlists")), 10_000L)) {
            "Multi-playlist assignment did not report added memberships and the existing-membership skip."
        }
        val assignedPlaylists = api.loadLibrary().playlists.associateBy { it.id }
        assertEquals("Existing membership should remain a single reference", 1, assignedPlaylists[pickerExistingId]?.trackIds?.count { it == fixture.id })
        assertTrue("The selected empty playlist should receive the track", fixture.id in assignedPlaylists[pickerEmptyId]?.trackIds.orEmpty())
        val createdPickerId = assignedPlaylists.values.single { it.name == "AVD picker created" }.id
        assertTrue("The in-place created playlist should receive the track", fixture.id in assignedPlaylists[createdPickerId]?.trackIds.orEmpty())

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            @Suppress("UNCHECKED_CAST")
            val current = MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }.get(activity) as List<MusicPlaylist>
            MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }
                .set(activity, current + MusicPlaylist("deleted-picker-target", "AVD stale playlist", emptyList(), "manual"))
            MainActivity::class.java.getDeclaredMethod("renderDestination", String::class.java).apply { isAccessible = true }
                .invoke(activity, "library")
        }
        onElement { contentDescription == "More actions for AVD FastAPI fixture" }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Add to playlist")), 5_000L)).click()
        checkNotNull(device.wait(Until.findObject(By.desc("AVD stale playlist, No tracks already present")), 5_000L)) {
            "The stale writable target regression fixture was not available."
        }.click()
        checkNotNull(device.findObject(By.text("Add to 1 playlist"))).click()
        checkNotNull(device.wait(Until.findObject(By.text("Some playlists were not updated")), 10_000L)) {
            "A deleted playlist target did not produce an honest per-target failure."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull { it.text?.toString()?.equals("Retry failed", ignoreCase = true) == true }) {
            "A failed playlist target did not offer a focused retry. Visible buttons: " +
                device.findObjects(By.clazz(Button::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("1 playlist selected")), 5_000L)) {
            "Retry failed did not preselect only the failed playlist target."
        }
        checkNotNull(device.findObject(By.text("Cancel"))).click()

        val bulkPlaylistId = api.createManualPlaylist("AVD bulk download fixture")
        api.addTrackToPlaylist(bulkPlaylistId, fixture.id)
        val playlistSnapshot = api.loadLibrary()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }.set(activity, playlistSnapshot.playlists)
            MainActivity::class.java.getDeclaredMethod("renderDestination", String::class.java).apply { isAccessible = true }
                .invoke(activity, "playlists")
        }
        onElement { contentDescription == "Playlists" }.click()
        checkNotNull(device.wait(Until.findObject(By.desc("Open AVD bulk download fixture")), 5_000L)) {
            "The synthetic manual playlist did not render."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Download 1 track")), 5_000L)) {
            "The playlist detail did not expose a scoped bulk-download action."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.text("Download 1 track from playlist AVD bulk download fixture?")), 5_000L)) {
            "Playlist download did not identify its snapshot and use the shared preflight."
        }
        checkNotNull(device.findObject(By.textContains("Selected: 1 track"))) {
            "Playlist preflight did not report its selected track count."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java))
            .firstOrNull { it.text?.equals("Cancel", ignoreCase = true) == true }) {
            "Could not cancel the playlist download preflight."
        }.click()

        checkNotNull(device.wait(Until.findObject(By.text("Download 1 track")), 5_000L)) {
            "The playlist's one-off download action was not available after cancelling its preflight."
        }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download 1 track from playlist AVD bulk download fixture?")), 5_000L)) {
            "The playlist download preflight did not reopen for confirmation."
        }
        checkNotNull(device.findObjects(By.clazz(Button::class.java)).firstOrNull {
            it.text?.equals("Download", ignoreCase = true) == true
        }) { "Could not confirm the one-off playlist download." }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Saved 1 track for offline playback")), 30_000L)) {
            "The playlist's one-off snapshot did not download its selected track."
        }
        val offlineStore = OfflineStore(context)
        assertTrue("A one-off playlist download should create a direct manual download reference", offlineStore.isManuallyDownloaded(api.savedAccountId(), fixture.id))

        onElement { contentDescription == "Downloads" }.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("free in app storage")), 5_000L)) {
            "The Downloads screen did not show actual free app-storage space separately from downloaded music."
        }
        checkNotNull(device.wait(Until.findObject(By.text("Account server storage")), 5_000L)) {
            "The Downloads screen did not show the separate account server-storage section."
        }
        val accountStorage = StorageUsagePresentation.summary(api.loadStorageUsage())
        checkNotNull(device.wait(Until.findObject(By.text(accountStorage)), 10_000L)) {
            "The Downloads screen did not show the authenticated account's server usage summary."
        }
        assertTrue(
            "Downloads should not offer Download all when every song is already on the device",
            device.wait(Until.gone(By.textContains("Download all songs")), 10_000L),
        )
        offlineStore.removeManualDownload(api.savedAccountId(), fixture.id)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
            MainActivity::class.java.getDeclaredMethod("refreshOfflineAvailability", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(activity, true)
        }
        val downloadAllButton = checkNotNull(device.wait(Until.findObject(By.textContains("Download all songs")), 5_000L)) {
            "The Downloads screen did not show its Download all songs button."
        }
        assertTrue("Could not capture QA Downloads bulk-action preview", device.takeScreenshot(File(context.cacheDir, "qa-downloads-bulk-action.png")))
        downloadAllButton.click()
        checkNotNull(device.wait(Until.findObject(By.textContains("Download all library tracks?")), 5_000L)) {
            "Download all did not explain the bulk download before starting."
        }
        checkNotNull(device.wait(Until.findObject(By.textContains("Selected: 1 track")), 5_000L)) {
            "The bulk preflight did not report selected and eligible track counts."
        }
        checkNotNull(device.findObject(By.textContains("Device free space"))) {
            "The bulk preflight did not report device free space."
        }
        assertTrue("Could not capture QA Download all confirmation", device.takeScreenshot(File(context.cacheDir, "qa-downloads-bulk-confirm.png")))
        val confirmDownload = device.findObjects(By.clazz(Button::class.java))
            .firstOrNull { it.text?.equals("Download all", ignoreCase = true) == true }
        checkNotNull(confirmDownload) { "Could not find the Download all confirmation button." }.click()
        val savedStatus = device.wait(Until.findObject(By.textContains("Saved 1 track for offline playback")), 60_000L)
        checkNotNull(savedStatus) {
            "The Download all action did not finish saving the synthetic track. Current UI text: " +
                device.findObjects(By.clazz(TextView::class.java)).mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString(" | ")
        }
        fixture = api.loadLibrary().tracks.single()
        try {
            assertNotNull(
                "Download all should publish a hash-verified manual offline reference",
                offlineStore.localFile(api.savedAccountId(), fixture.id, fixture.contentSha256, fixture.byteSize),
            )

            onElement { contentDescription == "Downloads" }.click()
            val offlinePlaylistId = api.createManualPlaylist("AVD offline-reference fixture")
            api.addTrackToPlaylist(offlinePlaylistId, fixture.id)
            val offlinePlaylistSnapshot = api.loadLibrary()
            val playlist = checkNotNull(offlinePlaylistSnapshot.playlists.singleOrNull { it.id == offlinePlaylistId })
            offlineStore.setPlaylistSync(api.savedAccountId(), playlist, true)
            offlineStore.download(api, api.savedAccountId(), fixture, "playlist", playlist.id)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                MainActivity::class.java.getDeclaredField("playlists").apply { isAccessible = true }.set(activity, offlinePlaylistSnapshot.playlists)
                MainActivity::class.java.getDeclaredMethod("renderDestination", String::class.java).apply { isAccessible = true }
                    .invoke(activity, "downloads")
            }
            checkNotNull(device.wait(Until.findObject(By.text("Stop keeping offline")), 5_000L)) {
                "A selected offline playlist did not expose Stop keeping offline on Downloads."
            }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Stop keeping AVD offline-reference fixture offline?")), 5_000L)) {
                "Stopping playlist sync did not explain its local-only effect."
            }
            checkNotNull(device.findObject(By.textContains("server music stay unchanged"))) {
                "The confirmation did not say that server music is preserved."
            }
            checkNotNull(device.findObjects(By.clazz(Button::class.java))
                .firstOrNull { it.text?.equals("Stop keeping offline", ignoreCase = true) == true }) {
                "Could not find the positive Stop keeping offline confirmation."
            }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Stopped keeping AVD offline-reference fixture offline on this device")), 10_000L)) {
                "The offline playlist selection was not removed."
            }
            assertTrue("Stopping playlist sync must keep the account selection disabled", !offlineStore.isPlaylistSyncEnabled(api.savedAccountId(), playlist.id))
            assertNotNull(
                "Stopping playlist sync must preserve the separate direct download",
                offlineStore.localFile(api.savedAccountId(), fixture.id, fixture.contentSha256, fixture.byteSize),
            )

            val downloadSearch = checkNotNull(device.wait(Until.findObject(By.desc("Search downloaded music")), 5_000L)) {
                "Downloads did not show a search field for saved tracks."
            }
            downloadSearch.setText("AVD FastAPI fixture")
            checkNotNull(device.wait(Until.findObject(By.text("Select all matching")), 5_000L)) {
                "Downloads did not show selection actions."
            }.click()
            checkNotNull(device.wait(Until.findObject(By.text("Remove selected downloads · 1")), 5_000L)) {
                "Select all matching did not select the synthetic saved track."
            }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Remove selected downloads?")), 5_000L)) {
                "Removing saved tracks did not show a local-storage confirmation."
            }
            checkNotNull(device.findObject(By.textContains("Estimated space freed:"))) {
                "Removal confirmation did not estimate reclaimable unique audio space."
            }
            checkNotNull(device.findObject(By.textContains("Only this device is affected"))) {
                "Removal confirmation did not explain its local-only scope."
            }
            val removeLocal = device.findObjects(By.clazz(Button::class.java))
                .firstOrNull { it.text?.equals("Remove from device", ignoreCase = true) == true }
            checkNotNull(removeLocal) { "Could not find Remove from device on the local removal confirmation." }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Removed 1 track from this device")), 10_000L)) {
                "The selected direct download was not removed from this device."
            }
            assertNull(
                "Removing a direct download should release its local audio when no other refs use it",
                offlineStore.localFile(api.savedAccountId(), fixture.id, fixture.contentSha256, fixture.byteSize),
            )
            assertEquals("Removing a download must not delete its server library track", 1, api.loadLibrary().tracks.size)

            onElement { contentDescription == "Library" }.click()
            val removableTrack = checkNotNull(device.wait(Until.findObject(By.descContains("AVD FastAPI fixture")), 5_000L))
            var swipeState = "unavailable"
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().single()
                val destination = MainActivity::class.java.getDeclaredField("activeDestination").apply { isAccessible = true }.get(activity)
                val offline = MainActivity::class.java.getDeclaredField("offlineMode").apply { isAccessible = true }.getBoolean(activity)
                val selected = MainActivity::class.java.getDeclaredField("selectedTrackIds").apply { isAccessible = true }.get(activity) as Set<*>
                swipeState = "destination=$destination, offline=$offline, selection=${selected.size}"
            }
            val swipeBounds = removableTrack.visibleBounds
            assertTrue("The track title must have room for a deliberate left swipe", swipeBounds.width() >= 160)
            device.swipe(swipeBounds.right - 12, swipeBounds.centerY(), swipeBounds.left + 12, swipeBounds.centerY(), 5)
            checkNotNull(device.wait(Until.findObject(By.textContains("Remove AVD FastAPI fixture from your library?")), 5_000L)) {
                "Swiping left on a Library track did not ask for confirmation before removing it ($swipeState, bounds=$swipeBounds). Visible text: " +
                    device.findObjects(By.pkg(context.packageName)).mapNotNull { it.text }.joinToString(" | ")
            }
            assertTrue("Removal confirmation must state that server audio is kept", device.findObjects(By.textContains("server’s audio file is kept")).isNotEmpty())
            val removeButton = device.findObjects(By.clazz(Button::class.java))
                .firstOrNull { it.text?.equals("Remove from library", ignoreCase = true) == true }
            checkNotNull(removeButton) {
                "Could not find the positive removal button. Visible buttons: " +
                    device.findObjects(By.clazz(Button::class.java)).mapNotNull { it.text?.toString() }.joinToString(" | ")
            }.click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Removed AVD FastAPI fixture from your library")), 10_000L)) {
                "The confirmed removal did not finish."
            }
            assertTrue("The isolated server library should no longer contain the removed item", api.loadLibrary().tracks.isEmpty())
            assertTrue("The app should finish the refreshed empty-library state", device.findObjects(By.text("Your library is empty")).isNotEmpty())
            assertNull(
                "Removing the library item should also release this device's offline copy",
                offlineStore.localFile(api.savedAccountId(), fixture.id, fixture.contentSha256, fixture.byteSize),
            )
        } finally {
            offlineStore.close()
        }
    }
}
