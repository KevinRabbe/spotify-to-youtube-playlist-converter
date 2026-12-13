package com.kevin.personalmusic

/** Moves one manual-playlist entry without losing duplicate IDs or other occurrences. */
internal object PlaylistOrderPolicy {
    fun move(trackIds: List<String>, index: Int, delta: Int): List<String>? {
        val target = index + delta
        if (index !in trackIds.indices || target !in trackIds.indices) return null
        return trackIds.toMutableList().apply { add(target, removeAt(index)) }
    }
}
