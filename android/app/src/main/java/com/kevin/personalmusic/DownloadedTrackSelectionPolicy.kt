package com.kevin.personalmusic

internal object DownloadedTrackSelectionPolicy {
    fun matching(tracks: List<Track>, query: String): List<Track> {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) return tracks
        return tracks.filter { track ->
            sequenceOf(track.title, track.artist, track.album).any { it.contains(needle, ignoreCase = true) }
        }
    }

    fun toggle(selectedIds: Set<String>, trackId: String): Set<String> = TrackSelectionPolicy.toggle(selectedIds, trackId)

    fun selectMatching(selectedIds: Set<String>, matchingTracks: List<Track>): Set<String> =
        selectedIds + matchingTracks.map { it.id }

    fun reconcile(selectedIds: Set<String>, downloadedIds: Set<String>): Set<String> = selectedIds intersect downloadedIds
}
