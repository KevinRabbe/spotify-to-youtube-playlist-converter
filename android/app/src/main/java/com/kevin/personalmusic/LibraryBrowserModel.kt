package com.kevin.personalmusic

import java.util.Locale

internal data class LibraryEntityGroup(val name: String, val tracks: List<Track>)

/** Pure filtering, ordering and grouping shared by Android Library browse modes. */
internal object LibraryBrowserModel {
    val sortFields = listOf("Title", "Artist", "Album", "Duration", "Play count")

    fun collectionScopeIds(collectionId: String?, collections: List<MusicCollection>): Set<String>? =
        collectionId?.let { id -> collections.firstOrNull { it.id == id }?.sourceIds ?: emptySet() }

    fun visible(
        tracks: List<Track>,
        query: String,
        favoritesOnly: Boolean,
        downloadedOnly: Boolean,
        offlineMode: Boolean,
        downloadedIds: Set<String>,
        selectedTag: String? = null,
        sortField: String = "Title",
        ascending: Boolean = true,
        collectionTrackIds: Set<String>? = null,
        ruleTrackIds: Set<String>? = null,
    ): List<Track> {
        val needle = query.trim().lowercase(Locale.ROOT)
        val filtered = tracks.filter { track ->
            (collectionTrackIds == null || track.id in collectionTrackIds) &&
                (ruleTrackIds == null || track.id in ruleTrackIds) &&
                (!favoritesOnly || track.favorite) &&
                (!downloadedOnly || track.id in downloadedIds) &&
                (!offlineMode || track.id in downloadedIds) &&
                (selectedTag == null || track.tags.any { it.equals(selectedTag, ignoreCase = true) }) &&
                (needle.isBlank() || listOf(track.title, track.artist, track.album).any { it.lowercase(Locale.ROOT).contains(needle) } || track.tags.any { it.lowercase(Locale.ROOT).contains(needle) })
        }
        val ordered = when (sortField) {
            "Artist" -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist })
            "Album" -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.album })
            "Duration" -> filtered.sortedBy { it.durationSeconds }
            "Play count" -> filtered.sortedWith(compareBy<Track> { it.playCount }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            else -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        }
        return if (ascending) ordered else ordered.asReversed()
    }

    fun artists(tracks: List<Track>): List<LibraryEntityGroup> = tracks.groupBy { it.artist.ifBlank { "Unknown artist" } }
        .map { (name, rows) -> LibraryEntityGroup(name, rows.sortedBy { it.title.lowercase(Locale.ROOT) }) }
        .sortedBy { it.name.lowercase(Locale.ROOT) }

    fun albums(tracks: List<Track>): List<LibraryEntityGroup> = tracks.groupBy {
        "${it.album.ifBlank { "Unknown album" }}\u0000${it.artist.ifBlank { "Unknown artist" }}"
    }
        .map { (key, rows) ->
            val first = rows.first()
            val album = first.album.ifBlank { "Unknown album" }
            val artist = first.artist.ifBlank { "Unknown artist" }
            LibraryEntityGroup("$album · $artist", rows.sortedBy { it.title.lowercase(Locale.ROOT) })
        }
        .sortedBy { it.name.lowercase(Locale.ROOT) }

    fun tags(tracks: List<Track>): List<LibraryEntityGroup> {
        val groups = linkedMapOf<String, Pair<String, MutableList<Track>>>()
        tracks.forEach { track ->
            track.tags.distinctBy { it.lowercase(Locale.ROOT) }.forEach { tag ->
                val key = tag.lowercase(Locale.ROOT)
                val entry = groups.getOrPut(key) { tag to mutableListOf() }
                entry.second.add(track)
            }
        }
        return groups.values.map { (name, rows) -> LibraryEntityGroup(name, rows.distinctBy { it.id }.sortedBy { it.title.lowercase(Locale.ROOT) }) }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }
}
