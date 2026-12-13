package com.kevin.personalmusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.content.ContentValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class OfflineStoreIntegrationTest {
    @Test
    fun removingSelectedManualDownloadsPreservesPlaylistAndOtherAccountReferences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "offline_bulk_remove_${java.util.UUID.randomUUID()}.db"
        val directory = File(context.filesDir, "offline-audio").apply { mkdirs() }
        val sharedBytes = "shared offline fixture".toByteArray()
        val unsharedBytes = "manual only fixture".toByteArray()
        val sharedHash = sha256(sharedBytes)
        val unsharedHash = sha256(unsharedBytes)
        val sharedFile = File(directory, sharedHash).apply { writeBytes(sharedBytes) }
        val unsharedFile = File(directory, unsharedHash).apply { writeBytes(unsharedBytes) }
        val account = "bulk-removal-account"
        val store = OfflineStore(context, databaseName)
        try {
            addOfflineRef(store, account, "shared-track", sharedHash, sharedBytes.size.toLong(), "manual", "shared-track")
            addOfflineRef(store, account, "shared-track", sharedHash, sharedBytes.size.toLong(), "playlist", "kept-playlist")
            addOfflineRef(store, "another-account", "shared-track", sharedHash, sharedBytes.size.toLong(), "manual", "shared-track")
            addOfflineRef(store, account, "manual-only-track", unsharedHash, unsharedBytes.size.toLong(), "manual", "manual-only-track")

            val preview = store.previewManualDownloadRemoval(account, setOf("shared-track", "manual-only-track"))
            assertEquals(2, preview.selectedTrackCount)
            assertEquals(2, preview.directDownloadTrackCount)
            assertEquals(1, preview.offlineCollectionTrackCount)
            assertEquals("Only the unshared unique blob can be reclaimed", unsharedBytes.size.toLong(), preview.reclaimableUniqueBytes)
            assertEquals(1, preview.retainedUniqueAudioFiles)
            assertEquals(sharedBytes.size.toLong(), preview.retainedUniqueBytes)

            assertEquals(2, store.removeManualDownloads(account, setOf("shared-track", "manual-only-track")))
            assertFalse(store.isManuallyDownloaded(account, "shared-track"))
            assertFalse(store.isManuallyDownloaded(account, "manual-only-track"))
            assertNotNull("A playlist ref on this device must keep the shared file available", store.localFile(account, "shared-track", sharedHash, sharedBytes.size.toLong()))
            assertTrue("The shared hash must remain while other references exist", sharedFile.exists())
            assertFalse("A blob with no remaining refs should be reclaimed", unsharedFile.exists())
            assertTrue("A different account's reference must remain intact", store.localFile("another-account", "shared-track", sharedHash, sharedBytes.size.toLong()) != null)
        } finally {
            store.close()
            context.deleteDatabase(databaseName)
            sharedFile.delete()
            unsharedFile.delete()
        }
    }

    @Test
    fun cachedLibraryPlaylistSelectionAndPendingEventsSurviveDatabaseReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        val account = "instrumentation-account"
        val otherAccount = "other-instrumentation-account"
        val track = Track(
            id = "track-a", title = "Fixture track", artist = "Fixture artist", album = "Fixture album",
            durationSeconds = 123, artworkUrl = "", contentSha256 = "a".repeat(64), byteSize = 4096,
            favorite = true, playCount = 17, skipCount = 3, lastPlayedAt = "2026-12-10T12:00:00Z", tags = listOf("road trip", "quiet"),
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

    @Test
    fun cachedSnapshotRetainsLibraryRuleMetadataAndV3MigrationPreservesLegacyRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        val account = "metadata-cache-account"
        val track = Track(
            id = "metadata-track", title = "Metadata fixture", artist = "Fixture artist", album = "Fixture album",
            durationSeconds = 245, artworkUrl = "", contentSha256 = "d".repeat(64), byteSize = 8192,
            favorite = true, playCount = 42, skipCount = 5, lastPlayedAt = "2026-12-11T08:30:00Z", tags = listOf("night drive", "favorite set"),
        )
        val databaseName = "offline_metadata_migration_${java.util.UUID.randomUUID()}.db"
        try {
            val current = OfflineStore(context, databaseName)
            current.saveSnapshot(account, LibrarySnapshot(account, listOf(track), emptyList()))
            current.close()

            val reopened = OfflineStore(context, databaseName)
            assertEquals("Offline cache should retain all fields used by library rules and intelligent shuffle", listOf(track), reopened.cachedSnapshot(account)?.tracks)
            reopened.close()
        } finally {
            context.deleteDatabase(databaseName)
        }

        val legacyName = "offline_v3_migration_${java.util.UUID.randomUUID()}.db"
        try {
            val legacy = context.openOrCreateDatabase(legacyName, 0, null)
            legacy.execSQL("CREATE TABLE cached_tracks (account_id TEXT NOT NULL, track_id TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, duration_seconds INTEGER NOT NULL, artwork_url TEXT NOT NULL, sha256 TEXT NOT NULL, byte_size INTEGER NOT NULL, favorite INTEGER NOT NULL, artwork_file TEXT NOT NULL DEFAULT '', PRIMARY KEY(account_id,track_id))")
            legacy.execSQL("CREATE TABLE cached_playlists (account_id TEXT NOT NULL, playlist_id TEXT NOT NULL, name TEXT NOT NULL, kind TEXT NOT NULL, track_ids TEXT NOT NULL, PRIMARY KEY(account_id,playlist_id))")
            legacy.execSQL("INSERT INTO cached_tracks(account_id,track_id,title,artist,album,duration_seconds,artwork_url,sha256,byte_size,favorite,artwork_file) VALUES ('legacy','kept','Legacy title','Legacy artist','Legacy album',90,'','${"e".repeat(64)}',512,1,'')")
            legacy.version = 3
            legacy.close()

            val migrated = OfflineStore(context, legacyName)
            val snapshot = migrated.cachedSnapshot("legacy")
            assertEquals("Version 3 cached tracks must survive the version 4 metadata migration", "Legacy title", snapshot?.tracks?.singleOrNull()?.title)
            assertEquals(0, snapshot?.tracks?.singleOrNull()?.playCount)
            assertEquals(0, snapshot?.tracks?.singleOrNull()?.skipCount)
            assertEquals("", snapshot?.tracks?.singleOrNull()?.lastPlayedAt)
            assertTrue(snapshot?.tracks?.singleOrNull()?.tags.orEmpty().isEmpty())
            assertEquals(4, migrated.readableDatabase.version)
            migrated.close()
        } finally {
            context.deleteDatabase(legacyName)
        }
    }

    @Test
    fun crashRecoveryDeletesOnlyUnreferencedFinalBlobsAndKeepsResumableParts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        val directory = File(context.filesDir, "offline-audio").apply { mkdirs() }
        val orphanHash = "b".repeat(64)
        val referencedHash = "c".repeat(64)
        val orphan = File(directory, orphanHash).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val partial = File(directory, "$orphanHash.part").apply { writeBytes(byteArrayOf(4, 5)) }
        val referenced = File(directory, referencedHash).apply { writeBytes(byteArrayOf(6, 7, 8)) }

        val beforeCrash = OfflineStore(context)
        val reference = ContentValues().apply {
            put("account_id", "recovery-account"); put("track_id", "referenced-track")
            put("sha256", referencedHash); put("byte_size", referenced.length())
            put("source_type", "manual"); put("source_id", "referenced-track")
        }
        assertTrue(beforeCrash.writableDatabase.insert("offline_track_refs", null, reference) != -1L)
        beforeCrash.close()

        val afterRestart = OfflineStore(context)
        assertEquals("Only the finalized file with no database reference is an orphan", 1, afterRestart.reconcileUnreferencedBlobs())
        assertFalse("Unreferenced finalized blob should be removed after restart", orphan.exists())
        assertTrue("Resumable partial download must be preserved", partial.exists())
        assertTrue("Referenced finalized blob must be preserved", referenced.exists())
        afterRestart.close()
    }

    private fun addOfflineRef(store: OfflineStore, account: String, trackId: String, hash: String, size: Long, type: String, source: String) {
        val values = ContentValues().apply {
            put("account_id", account); put("track_id", trackId); put("sha256", hash); put("byte_size", size)
            put("source_type", type); put("source_id", source)
        }
        assertTrue(store.writableDatabase.insert("offline_track_refs", null, values) != -1L)
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
