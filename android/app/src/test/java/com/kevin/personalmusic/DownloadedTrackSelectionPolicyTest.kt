package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadedTrackSelectionPolicyTest {
    private val tracks = listOf(
        Track("a", "Quiet Night", "North", "Night Drive", 100, "", "a".repeat(64), 100, false),
        Track("b", "Morning", "South", "Daylight", 90, "", "b".repeat(64), 90, false),
        Track("c", "Quiet Road", "South", "Night Drive", 80, "", "c".repeat(64), 80, false),
    )

    @Test
    fun searchMatchesTitleArtistAndAlbumWithoutCaseSensitivity() {
        assertEquals(listOf("a", "c"), DownloadedTrackSelectionPolicy.matching(tracks, "NIGHT DRIVE").map { it.id })
        assertEquals(listOf("b", "c"), DownloadedTrackSelectionPolicy.matching(tracks, "south").map { it.id })
        assertEquals(listOf("a", "c"), DownloadedTrackSelectionPolicy.matching(tracks, "quiet").map { it.id })
    }

    @Test
    fun selectingMatchingAddsToExistingSelectionAndReconcileKeepsHiddenMatches() {
        val selected = DownloadedTrackSelectionPolicy.selectMatching(setOf("b"), listOf(tracks[0], tracks[2]))
        assertEquals(setOf("a", "b", "c"), selected)
        assertEquals(setOf("a", "c"), DownloadedTrackSelectionPolicy.reconcile(selected, setOf("a", "c")))
    }

    @Test
    fun toggleAddsAndRemovesSelection() {
        assertEquals(setOf("a", "b"), DownloadedTrackSelectionPolicy.toggle(setOf("a"), "b"))
        assertEquals(setOf("a"), DownloadedTrackSelectionPolicy.toggle(setOf("a", "b"), "b"))
    }
}
