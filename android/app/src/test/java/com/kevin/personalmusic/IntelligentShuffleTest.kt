package com.kevin.personalmusic

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelligentShuffleTest {
    private fun track(id: String, artist: String, favorite: Boolean = false) = Track(
        id = id,
        title = id,
        artist = artist,
        album = "",
        durationSeconds = 120,
        artworkUrl = "",
        contentSha256 = "",
        byteSize = 0,
        favorite = favorite,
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
    fun fallsBackWhenOnlyOneArtistIsAvailable() {
        val tracks = listOf(track("a1", "Same"), track("a2", "same"), track("a3", " SAME "))
        assertEquals(3, IntelligentShuffle.order(tracks, Random(1)).size)
    }

    @Test
    fun favoriteWeightCanBeEnabledWithoutDroppingTracks() {
        val tracks = listOf(track("favorite", "A", favorite = true), track("regular", "B"))
        val favoriteFirst = (0 until 100).count { seed ->
            IntelligentShuffle.order(tracks, Random(seed), avoidSameArtist = false, favorFavorites = true).first().favorite
        }
        assertEquals(2, IntelligentShuffle.order(tracks, Random(31), avoidSameArtist = false, favorFavorites = true).size)
        assertTrue("Expected favorite weighting to affect ordering, got $favoriteFirst/100", favoriteFirst > 55)
    }
}
