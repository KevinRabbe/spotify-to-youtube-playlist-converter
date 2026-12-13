package com.kevin.personalmusic

import kotlin.random.Random
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelligentShuffleTest {
    private fun track(id: String, artist: String, favorite: Boolean = false, playCount: Int = 0, skipCount: Int = 0, lastPlayedAt: String = "") = Track(
        id = id,
        title = id,
        artist = artist,
        album = "",
        durationSeconds = 120,
        artworkUrl = "",
        contentSha256 = "",
        byteSize = 0,
        favorite = favorite,
        playCount = playCount,
        skipCount = skipCount,
        lastPlayedAt = lastPlayedAt,
    )

    @Test
    fun preservesEveryTrackExactlyOnce() {
        val source = listOf(track("a1", "A"), track("a2", "A"), track("b1", "B"), track("c1", "C"))
        val result = IntelligentShuffle.order(source, Random(17))
        assertEquals(source.map { it.id }.toSet(), result.map { it.id }.toSet())
        assertEquals(source.size, result.size)
    }

    @Test
    fun separatesArtistsWhenAValidOrderExists() {
        val tracks = listOf(track("a1", "Artist A"), track("a2", " artist a "), track("b1", "Artist B"), track("c1", "Artist C"))
        val shuffled = IntelligentShuffle.order(tracks, Random(5))
        assertFalse(shuffled.zipWithNext().any { (left, right) -> left.artist.trim().equals(right.artist.trim(), ignoreCase = true) })
    }

    @Test
    fun lookaheadAvoidsStrandingSameArtistTracksWhenAValidOrderExists() {
        val tracks = listOf(track("a1", "Artist A"), track("a2", " artist a "), track("b1", "Artist B"), track("c1", "Artist C"))
        repeat(100) { seed ->
            val shuffled = IntelligentShuffle.order(tracks, Random(seed))
            assertEquals(tracks.map { it.id }.toSet(), shuffled.map { it.id }.toSet())
            assertFalse("same artist adjacent for seed $seed", shuffled.zipWithNext().any { (left, right) ->
                left.artist.trim().equals(right.artist.trim(), ignoreCase = true)
            })
        }
    }

    @Test
    fun fallsBackWhenOnlyOneArtistIsAvailable() {
        val tracks = listOf(track("a1", "Same"), track("a2", "same"), track("a3", " SAME "))
        assertEquals(3, IntelligentShuffle.order(tracks, Random(1)).size)
    }

    @Test
    fun favoriteWeightCanBeEnabledWithoutDroppingTracks() {
        val tracks = listOf(track("favorite", "A", favorite = true), track("regular", "B"))
        val random = Random(31)
        val favoriteFirst = (0 until 1000).count {
            IntelligentShuffle.order(tracks, random, avoidSameArtist = false, favorFavorites = true).first().favorite
        }
        assertEquals(2, IntelligentShuffle.order(tracks, Random(31), avoidSameArtist = false, favorFavorites = true).size)
        assertTrue("Expected favorite weighting to affect ordering, got $favoriteFirst/1000", favoriteFirst > 550)
    }

    @Test
    fun discoveryWeightPrefersUnplayedAndLongUnheardTracks() {
        val now = Instant.parse("2026-12-10T00:00:00Z")
        val tracks = listOf(
            track("discovery", "A", playCount = 0),
            track("frequent", "B", playCount = 20, lastPlayedAt = "2026-12-09T00:00:00Z"),
        )
        val random = Random(89)
        val discoveryFirst = (0 until 1000).count {
            IntelligentShuffle.order(tracks, random, avoidSameArtist = false, discoverLessPlayed = true, now = now).first().id == "discovery"
        }
        assertTrue("Expected shuffle to surface an unplayed track more often, got $discoveryFirst/1000", discoveryFirst > 550)
    }

    @Test
    fun longUnheardPlayedTracksAreFavoredButUnknownHistoryIsNotTreatedAsOld() {
        val now = Instant.parse("2026-12-10T00:00:00Z")
        fun firstCount(left: Track, right: Track): Int {
            val random = Random(127)
            return (0 until 1000).count {
                IntelligentShuffle.order(listOf(left, right), random, avoidSameArtist = false, discoverLessPlayed = true, now = now).first().id == left.id
            }
        }
        val old = firstCount(track("old", "A", playCount = 5, lastPlayedAt = "2026-05-01"), track("recent", "B", playCount = 5, lastPlayedAt = "2026-12-09"))
        val unknown = firstCount(track("unknown", "A", playCount = 5), track("recent", "B", playCount = 5, lastPlayedAt = "2026-12-09"))
        assertTrue("Expected a long-unheard track to be favored, got $old/1000", old > 550)
        assertTrue("Missing history should not be assumed old, got $unknown/1000", unknown in 450..550)
    }

    @Test
    fun skippedTracksAreDownRankedWhenEnabled() {
        val tracks = listOf(track("often-skipped", "A", skipCount = 8), track("regular", "B"))
        val random = Random(211)
        val skippedFirst = (0 until 1000).count {
            IntelligentShuffle.order(tracks, random, avoidSameArtist = false, downRankSkipped = true).first().id == "often-skipped"
        }
        assertTrue("Expected skipped tracks to appear first less often, got $skippedFirst/1000", skippedFirst < 450)
    }
}
