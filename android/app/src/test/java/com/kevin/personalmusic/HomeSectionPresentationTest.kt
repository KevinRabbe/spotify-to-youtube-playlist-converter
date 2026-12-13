package com.kevin.personalmusic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSectionPresentationTest {
    @Test
    fun listeningAndFavoriteSectionsUseCompactTrackLists() {
        listOf("recently_played", "favorites", "recently_added", "frequently_played").forEach {
            assertTrue(HomeSectionPresentation.usesTrackList(it))
        }
        assertFalse(HomeSectionPresentation.isFeatured("favorites"))
    }

    @Test
    fun forgottenFavoritesAreFeaturedAndDiscoverySectionsStayCompact() {
        assertTrue(HomeSectionPresentation.isFeatured("forgotten_favorites"))
        assertFalse(HomeSectionPresentation.usesTrackList("rarely_played"))
        assertFalse(HomeSectionPresentation.usesTrackList("unplayed_tracks"))
    }
}
