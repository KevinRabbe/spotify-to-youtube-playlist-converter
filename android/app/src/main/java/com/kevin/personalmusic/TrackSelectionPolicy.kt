package com.kevin.personalmusic

/** Selection remains stable while search and filters change. */
internal object TrackSelectionPolicy {
    fun toggle(selected: Set<String>, trackId: String): Set<String> =
        if (trackId in selected) selected - trackId else selected + trackId

    fun selectVisible(selected: Set<String>, visibleTrackIds: List<String>): Set<String> = selected + visibleTrackIds

    fun clear(): Set<String> = emptySet()

    fun visibleCount(selected: Set<String>, visibleTrackIds: List<String>): Int = selected.count { it in visibleTrackIds }
}
