package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class CountLabelsTest {
    @Test
    fun homeSummaryUsesSingularLabelsForOneItem() {
        assertEquals("1 track", CountLabels.tracks(1))
        assertEquals("0 favorites", CountLabels.favorites(0))
        assertEquals("1 playlist", CountLabels.playlists(1))
        assertEquals("1 matching track", CountLabels.matchingTracks(1))
    }

    @Test
    fun collectionCountsUsePluralLabelsOtherwise() {
        assertEquals("0 tracks", CountLabels.tracks(0))
        assertEquals("2 tracks", CountLabels.tracks(2))
        assertEquals("2 matching tracks", CountLabels.matchingTracks(2))
        assertEquals("2 collections", CountLabels.of(2, "collection"))
        assertEquals("1 session", CountLabels.of(1, "session"))
        assertEquals("1 meaningful play", CountLabels.of(1, "meaningful play"))
        assertEquals("0 skips", CountLabels.of(0, "skip"))
    }
}
