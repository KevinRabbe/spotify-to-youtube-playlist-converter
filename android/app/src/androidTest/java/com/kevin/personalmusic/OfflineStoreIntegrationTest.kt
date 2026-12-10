package com.kevin.personalmusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineStoreIntegrationTest {
    @Test
    fun cachedLibraryPlaylistSelectionAndPendingEventsSurviveDatabaseReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        val account = "instrumentation-account"
        val otherAccount = "other-instrumentation-account"
        val track = Track(
            id = "track-a", title = "Fixture track", artist = "Fixture artist", album = "Fixture album",
            durationSeconds = 123, artworkUrl = "", contentSha256 = "a".repeat(64), byteSize = 4096,
            favorite = true,
        )
        val playlist = MusicPlaylist("playlist-a", "Fixture playlist", listOf(track.id), "manual")
        val store = OfflineStore(context)
        store.saveSnapshot(account, LibrarySnapshot(account, listOf(track), listOf(playlist)))
        store.setPlaylistSync(account, playlist, true)
        store.queueListeningEvent(account, track.id, "event-a", 8_000, "2026-12-10T12:00:00Z", "played")
        store.queueListeningEvent(otherAccount, track.id, "event-b", 12_000, "2026-12-10T12:01:00Z", "skipped")
        store.close()

        val reopened = OfflineStore(context)
        val cached = reopened.cachedSnapshot(account)
        assertNotNull("Cached account snapshot should survive a database reopen", cached)
        assertEquals(listOf(track), cached!!.tracks)
        assertEquals(listOf(playlist), cached.playlists)
        assertTrue("Playlist selection should survive a database reopen", reopened.isPlaylistSyncEnabled(account, playlist.id))
        assertEquals(listOf(PendingListeningEvent("event-a", track.id, 8_000, "2026-12-10T12:00:00Z", "played")), reopened.pendingEvents(account))
        assertEquals("Pending events must remain isolated by account", listOf("event-b"), reopened.pendingEvents(otherAccount).map { it.id })

        reopened.removeAcceptedEvents(setOf("event-a"))
        reopened.close()
        val afterAcknowledgement = OfflineStore(context)
        assertTrue("Acknowledged events must not return after reopening", afterAcknowledgement.pendingEvents(account).isEmpty())
        assertFalse("An unrelated account's pending event must remain", afterAcknowledgement.pendingEvents(otherAccount).isEmpty())
        afterAcknowledgement.close()
    }
}
