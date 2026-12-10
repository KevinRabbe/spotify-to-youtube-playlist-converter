package com.kevin.personalmusic

import kotlin.random.Random

/** Produces a full, duplicate-free order and avoids adjacent artists when possible. */
internal object IntelligentShuffle {
    fun order(tracks: List<Track>, random: Random = Random.Default): List<Track> {
        val remaining = tracks.toMutableList()
        val result = ArrayList<Track>(tracks.size)
        while (remaining.isNotEmpty()) {
            val previousArtist = result.lastOrNull()?.artist?.trim()?.lowercase().orEmpty()
            val spaced = if (previousArtist.isBlank()) remaining.indices.toList() else remaining.indices.filter {
                remaining[it].artist.trim().lowercase() != previousArtist
            }
            val candidates = if (spaced.isNotEmpty()) spaced else remaining.indices.toList()
            val chosen = candidates[random.nextInt(candidates.size)]
            result += remaining.removeAt(chosen)
        }
        return result
    }
}
