package com.kevin.personalmusic

import java.util.Locale

/** Local search over data already authorized and loaded for the current account. */
internal object GlobalSearchModel {
    fun tracks(rows: List<Track>, query: String): List<Track> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isBlank()) return emptyList()
        return rows.filter { track ->
            listOf(track.title, track.artist, track.album).any { it.lowercase(Locale.ROOT).contains(needle) } ||
                track.tags.any { it.lowercase(Locale.ROOT).contains(needle) }
        }
    }

    fun playlists(rows: List<MusicPlaylist>, query: String): List<MusicPlaylist> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isBlank()) return emptyList()
        return rows.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun groups(rows: List<LibraryEntityGroup>, query: String): List<LibraryEntityGroup> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isBlank()) return emptyList()
        return rows.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
    }
}
