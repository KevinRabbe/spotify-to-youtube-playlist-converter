package com.kevin.personalmusic

import kotlin.random.Random
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/** Produces a full, duplicate-free order and avoids adjacent artists when possible. */
internal object IntelligentShuffle {
    fun order(
        tracks: List<Track>,
        random: Random = Random.Default,
        avoidSameArtist: Boolean = true,
        favorFavorites: Boolean = false,
        discoverLessPlayed: Boolean = false,
        downRankSkipped: Boolean = false,
        now: Instant = Instant.now(),
    ): List<Track> {
        val remaining = tracks.toMutableList()
        val result = ArrayList<Track>(tracks.size)
        while (remaining.isNotEmpty()) {
            val previousArtist = result.lastOrNull()?.artist?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val spaced = if (!avoidSameArtist || previousArtist.isBlank()) remaining.indices.toList() else remaining.indices.filter {
                remaining[it].artist.trim().lowercase(Locale.ROOT) != previousArtist
            }
            var candidates = if (spaced.isNotEmpty()) spaced else remaining.indices.toList()
            if (avoidSameArtist) {
                val artistCounts = remaining.map { normalizeArtist(it.artist) }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
                val orderedCounts = artistCounts.values.sortedDescending()
                val maximum = orderedCounts.firstOrNull() ?: 0
                val second = orderedCounts.getOrNull(1) ?: 0
                val afterCount = remaining.size - 1
                val viable = candidates.filter { index ->
                    val artist = normalizeArtist(remaining[index].artist)
                    val count = artistCounts[artist] ?: 0
                    val maxAfter = if (count == maximum) maxOf(maximum - 1, second) else maximum
                    val blockedAfter = if (artist.isBlank()) 0 else count - 1
                    maxAfter <= (afterCount + 1) / 2 && (artist.isBlank() || blockedAfter <= afterCount / 2)
                }
                if (viable.isNotEmpty()) candidates = viable
            }
            val weighted = candidates.flatMap { index ->
                List(weight(remaining[index], favorFavorites, discoverLessPlayed, downRankSkipped, now)) { index }
            }
            val chosen = weighted[random.nextInt(weighted.size)]
            result += remaining.removeAt(chosen)
        }
        return result
    }

    private fun normalizeArtist(value: String): String = value.trim().lowercase(Locale.ROOT)

    private fun weight(track: Track, favorFavorites: Boolean, discoverLessPlayed: Boolean, downRankSkipped: Boolean, now: Instant): Int {
        var result = 3
        if (favorFavorites && track.favorite) result += 2
        if (discoverLessPlayed) {
            result += when {
                track.playCount <= 0 -> 3
                track.playCount <= 2 -> 2
                track.playCount <= 10 -> 1
                else -> 0
            }
            val lastPlayed = track.lastPlayedAt.takeIf { it.isNotBlank() }?.let { value ->
                runCatching { Instant.parse(value) }.getOrNull()
                    ?: runCatching { LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()
            }
            val ageDays = lastPlayed?.let { Duration.between(it, now).toDays().coerceAtLeast(0) } ?: -1L
            result += when {
                ageDays >= 90 -> 2
                ageDays >= 30 -> 1
                else -> 0
            }
        }
        if (downRankSkipped) result = (result - track.skipCount.coerceIn(0, 2)).coerceAtLeast(1)
        return result
    }
}
