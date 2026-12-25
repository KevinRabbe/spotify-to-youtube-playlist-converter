package com.kevin.personalmusic

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant

data class PlaylistSyncReport(val downloaded: Int, val failures: List<String>, val deferredByWifiOnly: Boolean = false)

data class ManualDownloadRemovalPreview(
    val selectedTrackCount: Int,
    val directDownloadTrackCount: Int,
    val offlineCollectionTrackCount: Int,
    val reclaimableUniqueBytes: Long,
    val retainedUniqueAudioFiles: Int,
    val retainedUniqueBytes: Long,
)

/** Hash-addressed app-private audio, cached catalog metadata, playlist sync selections and pending events. */
class OfflineStore(context: Context, databaseName: String = "offline_library.db") : SQLiteOpenHelper(context.applicationContext, databaseName, null, 4) {
    private val appContext = context.applicationContext
    private val blobDirectory = File(appContext.filesDir, "offline-audio").apply { mkdirs() }
    private val artworkDirectory = File(appContext.filesDir, "offline-artwork").apply { mkdirs() }
    private val preferences = appContext.getSharedPreferences("offline_preferences", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) = createSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createSchema(db)
            db.execSQL(
                "INSERT OR IGNORE INTO offline_track_refs(account_id,track_id,sha256,byte_size,source_type,source_id) " +
                    "SELECT account_id,track_id,sha256,byte_size,'manual',track_id FROM offline_tracks"
            )
            db.execSQL("DROP TABLE offline_tracks")
        }
        if (oldVersion < 3) {
            val hasEventType = db.rawQuery("PRAGMA table_info(pending_listening_events)", null).use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(nameIndex) else null }.any { it == "event_type" }
            }
            if (!hasEventType) db.execSQL("ALTER TABLE pending_listening_events ADD COLUMN event_type TEXT NOT NULL DEFAULT 'played'")
        }
        if (oldVersion < 4) {
            addColumnIfMissing(db, "cached_tracks", "play_count", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "cached_tracks", "skip_count", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "cached_tracks", "last_played_at", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "cached_tracks", "tags_json", "TEXT NOT NULL DEFAULT '[]'")
        }
    }

    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, column: String, definition: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            generateSequence { if (cursor.moveToNext()) cursor.getString(nameIndex) else null }.any { it == column }
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
    }

    private fun createSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE offline_track_refs (account_id TEXT NOT NULL, track_id TEXT NOT NULL, sha256 TEXT NOT NULL, byte_size INTEGER NOT NULL, source_type TEXT NOT NULL, source_id TEXT NOT NULL, PRIMARY KEY(account_id,track_id,source_type,source_id))")
        db.execSQL("CREATE INDEX offline_track_refs_sha ON offline_track_refs(sha256)")
        db.execSQL("CREATE TABLE cached_tracks (account_id TEXT NOT NULL, track_id TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, duration_seconds INTEGER NOT NULL, artwork_url TEXT NOT NULL, sha256 TEXT NOT NULL, byte_size INTEGER NOT NULL, favorite INTEGER NOT NULL, artwork_file TEXT NOT NULL DEFAULT '', play_count INTEGER NOT NULL DEFAULT 0, skip_count INTEGER NOT NULL DEFAULT 0, last_played_at TEXT NOT NULL DEFAULT '', tags_json TEXT NOT NULL DEFAULT '[]', PRIMARY KEY(account_id,track_id))")
        db.execSQL("CREATE TABLE cached_playlists (account_id TEXT NOT NULL, playlist_id TEXT NOT NULL, name TEXT NOT NULL, kind TEXT NOT NULL, track_ids TEXT NOT NULL, PRIMARY KEY(account_id,playlist_id))")
        db.execSQL("CREATE TABLE playlist_sync (account_id TEXT NOT NULL, playlist_id TEXT NOT NULL, name TEXT NOT NULL, kind TEXT NOT NULL, enabled INTEGER NOT NULL, synced_at TEXT NOT NULL DEFAULT '', PRIMARY KEY(account_id,playlist_id))")
        db.execSQL("CREATE TABLE pending_listening_events (id TEXT PRIMARY KEY, account_id TEXT NOT NULL, track_id TEXT NOT NULL, listened_ms INTEGER NOT NULL, occurred_at TEXT NOT NULL, event_type TEXT NOT NULL DEFAULT 'played')")
    }

    fun localFile(accountId: String, trackId: String, expectedHash: String, expectedSize: Long): File? {
        if (accountId.isBlank() || !validHash(expectedHash)) return null
        val db = readableDatabase
        db.query(
            "offline_track_refs", arrayOf("sha256", "byte_size"),
            "account_id=? AND track_id=? AND sha256=? AND byte_size=?",
            arrayOf(accountId, trackId, expectedHash, expectedSize.toString()), null, null, null
        ).use { cursor -> if (!cursor.moveToFirst()) return null }
        return blobFile(expectedHash).takeIf { ContentHashFiles.matches(it, expectedSize, expectedHash) }
    }

    fun download(
        api: ServerApi,
        accountId: String,
        track: Track,
        sourceType: String = "manual",
        sourceId: String = track.id,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): File {
        val (file, obsoleteHash) = OfflineBlobLocks.withHash(track.contentSha256) {
            downloadLocked(api, accountId, track, sourceType, sourceId, onProgress)
        }
        obsoleteHash?.let(::deleteBlobIfUnreferenced)
        return file
    }

    private fun downloadLocked(
        api: ServerApi,
        accountId: String,
        track: Track,
        sourceType: String,
        sourceId: String,
        onProgress: (Long, Long) -> Unit
    ): Pair<File, String?> {
        if (accountId.isBlank() || !validHash(track.contentSha256) || track.byteSize <= 0) {
            throw IOException("This track does not have a verified server content manifest.")
        }
        if (sourceType !in setOf("manual", "playlist")) throw IOException("Invalid offline reference type.")
        if (sourceType == "manual" && isManuallyDownloaded(accountId, track.id)) {
            localFile(accountId, track.id, track.contentSha256, track.byteSize)?.let { return it to null }
        }
        val destination = blobFile(track.contentSha256)
        val part = File(blobDirectory, "${track.contentSha256}.part")
        if (!ContentHashFiles.matches(destination, track.byteSize, track.contentSha256)) {
            if (destination.exists() && !destination.delete()) throw IOException("Could not remove a corrupt offline file before retrying its download.")
            api.downloadTrack(track, part, onProgress)
            if (!ContentHashFiles.matches(part, track.byteSize, track.contentSha256)) {
                throw IOException("Downloaded audio did not match the server's SHA-256 and size. The partial file was kept for resume.")
            }
            if (!part.renameTo(destination)) throw IOException("Could not finalize the verified offline file.")
        }
        val values = ContentValues().apply {
            put("account_id", accountId); put("track_id", track.id); put("sha256", track.contentSha256)
            put("byte_size", track.byteSize); put("source_type", sourceType); put("source_id", sourceId)
        }
        val db = writableDatabase
        val oldHash = db.query(
            "offline_track_refs", arrayOf("sha256"),
            "account_id=? AND track_id=? AND source_type=? AND source_id=?",
            arrayOf(accountId, track.id, sourceType, sourceId), null, null, null
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        val inserted = db.insertWithOnConflict("offline_track_refs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        val obsoleteHash = oldHash?.takeIf { inserted != -1L && it != track.contentSha256 }
        return destination to obsoleteHash
    }

    fun downloadSerialized(
        api: ServerApi, accountId: String, track: Track, sourceType: String, sourceId: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ) = download(api, accountId, track, sourceType, sourceId, onProgress)

    fun removeManualDownload(accountId: String, trackId: String) = removeReference(accountId, trackId, "manual", trackId)

    fun previewManualDownloadRemoval(accountId: String, trackIds: Collection<String>): ManualDownloadRemovalPreview {
        val selectedIds = trackIds.filter(String::isNotBlank).toSet()
        if (accountId.isBlank() || selectedIds.isEmpty()) return ManualDownloadRemovalPreview(0, 0, 0, 0L, 0, 0L)
        val references = mutableListOf<RemovalReference>()
        selectedIds.toList().chunked(400).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val args = arrayOf(accountId) + chunk
            readableDatabase.query(
                "offline_track_refs",
                arrayOf("track_id", "sha256", "byte_size", "source_type", "source_id"),
                "account_id=? AND track_id IN ($placeholders)",
                args,
                null,
                null,
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) references += RemovalReference(
                    trackId = cursor.getString(0),
                    sha256 = cursor.getString(1),
                    byteSize = cursor.getLong(2),
                    sourceType = cursor.getString(3),
                    sourceId = cursor.getString(4),
                )
            }
        }
        val manual = references.filter { it.sourceType == "manual" && it.sourceId == it.trackId }
        val manualIds = manual.mapTo(mutableSetOf()) { it.trackId }
        val collectionIds = references.filter { it.sourceType == "playlist" }.mapTo(mutableSetOf()) { it.trackId }
        val byHash = manual.groupBy { it.sha256.lowercase() }
        var reclaimableBytes = 0L
        var retainedBytes = 0L
        var retainedFiles = 0
        byHash.forEach { (hash, rows) ->
            val totalReferences = readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM offline_track_refs WHERE sha256=?",
                arrayOf(hash),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            val uniqueBytes = rows.maxOfOrNull { it.byteSize }?.coerceAtLeast(0L) ?: 0L
            if (totalReferences <= rows.size) reclaimableBytes += uniqueBytes
            else {
                retainedFiles++
                retainedBytes += uniqueBytes
            }
        }
        return ManualDownloadRemovalPreview(
            selectedTrackCount = selectedIds.size,
            directDownloadTrackCount = manualIds.size,
            offlineCollectionTrackCount = collectionIds.size,
            reclaimableUniqueBytes = reclaimableBytes,
            retainedUniqueAudioFiles = retainedFiles,
            retainedUniqueBytes = retainedBytes,
        )
    }

    fun removeManualDownloads(accountId: String, trackIds: Collection<String>): Int {
        if (accountId.isBlank()) return 0
        var removed = 0
        trackIds.asSequence().filter(String::isNotBlank).distinct().forEach { trackId ->
            if (isManuallyDownloaded(accountId, trackId)) {
                removeManualDownload(accountId, trackId)
                removed++
            }
        }
        return removed
    }

    fun isManuallyDownloaded(accountId: String, trackId: String): Boolean = readableDatabase.query(
        "offline_track_refs", arrayOf("track_id"), "account_id=? AND track_id=? AND source_type='manual' AND source_id=?",
        arrayOf(accountId, trackId, trackId), null, null, null
    ).use { it.moveToFirst() }

    fun setPlaylistSync(accountId: String, playlist: MusicPlaylist, enabled: Boolean) {
        if (accountId.isBlank()) return
        OfflineSyncLocks.withAccount(accountId) {
            val values = ContentValues().apply {
                put("account_id", accountId); put("playlist_id", playlist.id); put("name", playlist.name)
                put("kind", playlist.kind); put("enabled", if (enabled) 1 else 0)
            }
            writableDatabase.insertWithOnConflict("playlist_sync", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            if (!enabled) removePlaylistReferences(accountId, playlist.id, emptySet())
        }
    }

    fun isPlaylistSyncEnabled(accountId: String, playlistId: String): Boolean = readableDatabase.rawQuery(
        "SELECT enabled FROM playlist_sync WHERE account_id=? AND playlist_id=?", arrayOf(accountId, playlistId)
    ).use { it.moveToFirst() && it.getInt(0) != 0 }

    fun hasBackgroundSyncWork(accountId: String): Boolean {
        val hasPlaylists = readableDatabase.rawQuery(
            "SELECT 1 FROM playlist_sync WHERE account_id=? AND enabled=1 LIMIT 1", arrayOf(accountId)
        ).use { it.moveToFirst() }
        val hasEvents = readableDatabase.rawQuery(
            "SELECT 1 FROM pending_listening_events WHERE account_id=? LIMIT 1", arrayOf(accountId)
        ).use { it.moveToFirst() }
        return hasPlaylists || hasEvents
    }

    fun wifiOnly(): Boolean = preferences.getBoolean("wifi_only", true)
    fun setWifiOnly(enabled: Boolean) { preferences.edit().putBoolean("wifi_only", enabled).apply() }
    fun setBackgroundSyncFailed(accountId: String, failed: Boolean) {
        if (accountId.isBlank()) return
        preferences.edit().putBoolean(OfflineSyncStatusPolicy.failurePreferenceKey(accountId), failed).apply()
    }
    fun backgroundSyncFailureMessage(accountId: String): String? =
        if (accountId.isNotBlank() && preferences.getBoolean(OfflineSyncStatusPolicy.failurePreferenceKey(accountId), false)) {
            OfflineSyncStatusPolicy.FAILURE_MESSAGE
        } else null
    fun avoidSameArtistOnShuffle(): Boolean = preferences.getBoolean("shuffle_avoid_same_artist", true)
    fun setAvoidSameArtistOnShuffle(enabled: Boolean) { preferences.edit().putBoolean("shuffle_avoid_same_artist", enabled).apply() }
    fun favorFavoritesOnShuffle(): Boolean = preferences.getBoolean("shuffle_favor_favorites", false)
    fun setFavorFavoritesOnShuffle(enabled: Boolean) { preferences.edit().putBoolean("shuffle_favor_favorites", enabled).apply() }
    fun discoverLessPlayedOnShuffle(): Boolean = preferences.getBoolean("shuffle_discover_less_played", false)
    fun setDiscoverLessPlayedOnShuffle(enabled: Boolean) { preferences.edit().putBoolean("shuffle_discover_less_played", enabled).apply() }
    fun downRankSkippedOnShuffle(): Boolean = preferences.getBoolean("shuffle_down_rank_skipped", false)
    fun setDownRankSkippedOnShuffle(enabled: Boolean) { preferences.edit().putBoolean("shuffle_down_rank_skipped", enabled).apply() }

    fun isOnWifi(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun saveSnapshot(accountId: String, snapshot: LibrarySnapshot) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val savedArtwork = mutableMapOf<String, String>()
            db.query("cached_tracks", arrayOf("track_id", "artwork_file"), "account_id=?", arrayOf(accountId), null, null, null).use { cursor ->
                while (cursor.moveToNext()) savedArtwork[cursor.getString(0)] = cursor.getString(1)
            }
            db.delete("cached_tracks", "account_id=?", arrayOf(accountId))
            snapshot.tracks.forEach { track ->
                val values = ContentValues().apply {
                    put("account_id", accountId); put("track_id", track.id); put("title", track.title)
                    put("artist", track.artist); put("album", track.album); put("duration_seconds", track.durationSeconds)
                    put("artwork_url", track.artworkUrl); put("sha256", track.contentSha256); put("byte_size", track.byteSize)
                    put("favorite", if (track.favorite) 1 else 0); put("artwork_file", savedArtwork[track.id] ?: track.artworkFile)
                    put("play_count", track.playCount); put("skip_count", track.skipCount)
                    put("last_played_at", track.lastPlayedAt); put("tags_json", JSONArray(track.tags).toString())
                }
                db.insertWithOnConflict("cached_tracks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.delete("cached_playlists", "account_id=?", arrayOf(accountId))
            snapshot.playlists.forEach { playlist ->
                val values = ContentValues().apply {
                    put("account_id", accountId); put("playlist_id", playlist.id); put("name", playlist.name)
                    put("kind", playlist.kind); put("track_ids", JSONArray(playlist.trackIds).toString())
                }
                db.insertWithOnConflict("cached_playlists", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                val selected = ContentValues().apply {
                    put("account_id", accountId); put("playlist_id", playlist.id); put("name", playlist.name)
                    put("kind", playlist.kind); put("enabled", 0)
                }
                db.insertWithOnConflict("playlist_sync", null, selected, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun cachedSnapshot(accountId: String, onlyOfflineTracks: Boolean = false): LibrarySnapshot? {
        if (accountId.isBlank()) return null
        val db = readableDatabase
        val tracks = mutableListOf<Track>()
        db.query("cached_tracks", arrayOf("track_id", "title", "artist", "album", "duration_seconds", "artwork_url", "sha256", "byte_size", "favorite", "artwork_file", "play_count", "skip_count", "last_played_at", "tags_json"), "account_id=?", arrayOf(accountId), null, null, "title COLLATE NOCASE").use { cursor ->
            while (cursor.moveToNext()) {
                val tags = runCatching { JSONArray(cursor.getString(13)) }.getOrElse { JSONArray() }
                val track = Track(
                    id = cursor.getString(0), title = cursor.getString(1), artist = cursor.getString(2), album = cursor.getString(3),
                    durationSeconds = cursor.getLong(4), artworkUrl = cursor.getString(5), contentSha256 = cursor.getString(6),
                    byteSize = cursor.getLong(7), favorite = cursor.getInt(8) != 0, artworkFile = cursor.getString(9),
                    playCount = cursor.getInt(10), skipCount = cursor.getInt(11), lastPlayedAt = cursor.getString(12),
                    tags = List(tags.length()) { tags.optString(it) },
                )
                if (!onlyOfflineTracks || localFile(accountId, track.id, track.contentSha256, track.byteSize) != null) tracks += track
            }
        }
        val offlineIds = tracks.mapTo(mutableSetOf()) { it.id }
        val playlists = mutableListOf<MusicPlaylist>()
        db.query("cached_playlists", arrayOf("playlist_id", "name", "kind", "track_ids"), "account_id=?", arrayOf(accountId), null, null, "name COLLATE NOCASE").use { cursor ->
            while (cursor.moveToNext()) {
                val ids = JSONArray(cursor.getString(3))
                val trackIds = List(ids.length()) { ids.optString(it) }.filter { !onlyOfflineTracks || it in offlineIds }
                playlists += MusicPlaylist(cursor.getString(0), cursor.getString(1), trackIds, cursor.getString(2))
            }
        }
        return LibrarySnapshot(accountId, tracks, playlists)
    }

    fun syncSelectedPlaylists(
        api: ServerApi, accountId: String, snapshot: LibrarySnapshot,
        onProgress: (String, Long, Long) -> Unit = { _, _, _ -> }
    ): PlaylistSyncReport {
        if (accountId.isBlank()) return PlaylistSyncReport(0, emptyList())
        return OfflineSyncLocks.withAccount(accountId) {
            reconcileUnreferencedBlobs()
            syncSelectedPlaylistsLocked(api, accountId, snapshot, onProgress)
        }
    }

    private fun syncSelectedPlaylistsLocked(
        api: ServerApi, accountId: String, snapshot: LibrarySnapshot,
        onProgress: (String, Long, Long) -> Unit
    ): PlaylistSyncReport {
        val selected = readableDatabase.query("playlist_sync", arrayOf("playlist_id"), "account_id=? AND enabled=1", arrayOf(accountId), null, null, null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        val currentPlaylistIds = snapshot.playlists.mapTo(mutableSetOf()) { it.id }
        (selected - currentPlaylistIds).forEach { removedPlaylist ->
            writableDatabase.delete("playlist_sync", "account_id=? AND playlist_id=?", arrayOf(accountId, removedPlaylist))
            removePlaylistReferences(accountId, removedPlaylist, emptySet())
        }
        val activeSelected = selected intersect currentPlaylistIds
        val byId = snapshot.tracks.associateBy { it.id }
        pruneStaleReferences(accountId, byId)
        if (activeSelected.isNotEmpty() && wifiOnly() && !isOnWifi()) return PlaylistSyncReport(0, emptyList(), deferredByWifiOnly = true)
        var downloaded = 0
        val failures = mutableListOf<String>()
        snapshot.playlists.filter { it.id in activeSelected }.forEach { playlist ->
            var complete = true
            val desired = playlist.trackIds.toSet()
            // Apply removals immediately. A failure downloading a remaining song must not
            // keep tracks that the user already removed from this synced playlist.
            removePlaylistReferences(accountId, playlist.id, desired)
            playlist.trackIds.distinct().forEach trackLoop@ { trackId ->
                val track = byId[trackId]
                if (track == null) { complete = false; failures += "${playlist.name}: a track is no longer available"; return@trackLoop }
                try {
                    downloadSerialized(api, accountId, track, "playlist", playlist.id) { done, total -> onProgress(track.title, done, total) }
                    downloaded++
                } catch (error: Exception) {
                    complete = false
                    failures += "${track.title}: ${error.message ?: "download failed"}"
                }
            }
            if (complete) {
                val values = ContentValues().apply { put("synced_at", Instant.now().toString()) }
                writableDatabase.update("playlist_sync", values, "account_id=? AND playlist_id=?", arrayOf(accountId, playlist.id))
            }
        }
        return PlaylistSyncReport(downloaded, failures)
    }

    /** Removes verified-blob leftovers after crashes; partial files remain available for HTTP resume. */
    fun reconcileUnreferencedBlobs(): Int {
        val files = blobDirectory.listFiles()?.filter { it.isFile } ?: return 0
        val db = readableDatabase
        val referenced = db.rawQuery("SELECT DISTINCT sha256 FROM offline_track_refs", null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        val orphans = OfflineBlobRecoveryPolicy.orphanBlobNames(files.map { it.name }, referenced)
        var removed = 0
        orphans.forEach { hash ->
            OfflineBlobLocks.withHash(hash) {
                val count = writableDatabase.rawQuery("SELECT COUNT(*) FROM offline_track_refs WHERE sha256=?", arrayOf(hash))
                    .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
                if (count == 0 && blobFile(hash).delete()) removed++
            }
        }
        return removed
    }

    fun cacheArtwork(api: ServerApi, accountId: String, track: Track): File? {
        if (track.artworkUrl.isBlank() || (wifiOnly() && !isOnWifi())) return null
        localArtwork(accountId, track.id)?.let { return it }
        val bytes = api.artworkBytes(track.artworkUrl) ?: return null
        val hash = sha256(bytes)
        val file = File(artworkDirectory, "$hash.art")
        if (!file.isFile) {
            // Songs of one album share a cover and can be fetched at the same time.
            val temp = File.createTempFile(hash, ".part", artworkDirectory)
            FileOutputStream(temp).use { it.write(bytes); it.fd.sync() }
            if (!temp.renameTo(file)) throw IOException("Could not finalize cached artwork.")
        }
        writableDatabase.update("cached_tracks", ContentValues().apply { put("artwork_file", file.absolutePath) }, "account_id=? AND track_id=?", arrayOf(accountId, track.id))
        return file
    }

    fun localArtwork(accountId: String, trackId: String): File? = readableDatabase.query(
        "cached_tracks", arrayOf("artwork_file"), "account_id=? AND track_id=?", arrayOf(accountId, trackId), null, null, null
    ).use { cursor ->
        if (!cursor.moveToFirst()) null else cursor.getString(0).takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
    }

    fun queueListeningEvent(accountId: String, trackId: String, eventId: String, listenedMs: Long, occurredAt: String, eventType: String = "played") {
        if (accountId.isBlank() || trackId.isBlank() || eventId.isBlank() || listenedMs < 1_000 || eventType !in setOf("played", "skipped")) return
        val values = ContentValues().apply {
            put("id", eventId); put("account_id", accountId)
            put("track_id", trackId); put("listened_ms", listenedMs); put("occurred_at", occurredAt); put("event_type", eventType)
        }
        val inserted = writableDatabase.insertWithOnConflict("pending_listening_events", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        if (inserted != -1L) PlaylistSyncScheduler.refresh(appContext)
    }

    fun pendingEvents(accountId: String): List<PendingListeningEvent> = readableDatabase.query(
        "pending_listening_events", arrayOf("id", "track_id", "listened_ms", "occurred_at", "event_type"), "account_id=?", arrayOf(accountId), null, null, "occurred_at", "500"
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(PendingListeningEvent(cursor.getString(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3), cursor.getString(4))) } }

    fun removeAcceptedEvents(ids: Set<String>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { db.delete("pending_listening_events", "id=?", arrayOf(it)) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    private fun removePlaylistReferences(accountId: String, playlistId: String, keepTrackIds: Set<String>) {
        val db = writableDatabase
        val existing = mutableListOf<Pair<String, String>>()
        db.query("offline_track_refs", arrayOf("track_id", "sha256"), "account_id=? AND source_type='playlist' AND source_id=?", arrayOf(accountId, playlistId), null, null, null).use { cursor ->
            while (cursor.moveToNext()) existing += cursor.getString(0) to cursor.getString(1)
        }
        val removedTrackIds = OfflineReferencePolicy.removedPlaylistTrackIds(existing.mapTo(mutableSetOf()) { it.first }, keepTrackIds)
        val remove = existing.filter { it.first in removedTrackIds }
        db.beginTransaction()
        try {
            remove.forEach { (trackId, hash) ->
                db.delete("offline_track_refs", "account_id=? AND track_id=? AND source_type='playlist' AND source_id=?", arrayOf(accountId, trackId, playlistId))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        remove.map { it.second }.distinct().forEach(::deleteBlobIfUnreferenced)
    }

    private fun pruneStaleReferences(accountId: String, currentTracks: Map<String, Track>) {
        val db = writableDatabase
        val stale = mutableListOf<Pair<String, String>>()
        db.query("offline_track_refs", arrayOf("track_id", "sha256", "byte_size"), "account_id=?", arrayOf(accountId), null, null, null).use { cursor ->
            while (cursor.moveToNext()) {
                val trackId = cursor.getString(0)
                val current = currentTracks[trackId]?.let { OfflineContentIdentity(it.contentSha256, it.byteSize) }
                if (!OfflineReferencePolicy.matchesCurrentContent(cursor.getString(1), cursor.getLong(2), current)) {
                    stale += trackId to cursor.getString(1)
                }
            }
        }
        if (stale.isEmpty()) return
        db.beginTransaction()
        try {
            stale.forEach { (trackId, hash) ->
                db.delete("offline_track_refs", "account_id=? AND track_id=?", arrayOf(accountId, trackId))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        stale.map { it.second }.distinct().forEach(::deleteBlobIfUnreferenced)
    }

    private fun removeReference(accountId: String, trackId: String, sourceType: String, sourceId: String) {
        val db = writableDatabase
        val hash = db.query("offline_track_refs", arrayOf("sha256"), "account_id=? AND track_id=? AND source_type=? AND source_id=?", arrayOf(accountId, trackId, sourceType, sourceId), null, null, null).use { if (it.moveToFirst()) it.getString(0) else null } ?: return
        db.delete("offline_track_refs", "account_id=? AND track_id=? AND source_type=? AND source_id=?", arrayOf(accountId, trackId, sourceType, sourceId))
        deleteBlobIfUnreferenced(hash)
    }

    private fun deleteBlobIfUnreferenced(hash: String) {
        OfflineBlobLocks.withHash(hash) {
            val db = writableDatabase
            val count = db.rawQuery("SELECT COUNT(*) FROM offline_track_refs WHERE sha256=?", arrayOf(hash)).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            if (count == 0) blobFile(hash).delete()
        }
    }

    private fun blobFile(hash: String) = File(blobDirectory, hash)
    private fun validHash(value: String) = value.matches(Regex("[a-fA-F0-9]{64}"))

    private data class RemovalReference(
        val trackId: String,
        val sha256: String,
        val byteSize: Long,
        val sourceType: String,
        val sourceId: String,
    )

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

}
