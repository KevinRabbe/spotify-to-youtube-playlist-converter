package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidUiTest {
    @Test
    fun durationUsesCompactMinuteAndSecondFormat() {
        assertEquals("—", AndroidUi.duration(0))
        assertEquals("—", AndroidUi.duration(-5))
        assertEquals("0:07", AndroidUi.duration(7))
        assertEquals("12:34", AndroidUi.duration(754))
    }

    @Test
    fun storageSizesUseStableEnglishDecimalFormatting() {
        assertEquals("0 B", AndroidUi.bytes(0))
        assertEquals("1 KB", AndroidUi.bytes(1024))
        assertEquals("2 MB", AndroidUi.bytes(2L * 1024 * 1024))
        assertEquals("1.5 GB", AndroidUi.bytes(1536L * 1024 * 1024))
    }

    @Test
    fun homeSectionSelectionPreservesOrderAndRejectsUnknownEntries() {
        val saved = listOf("favorites", "unknown", "recently_played", "favorites")
        assertEquals(listOf("favorites", "recently_played"), HomeSectionSelection.normalize(saved))
        assertEquals(listOf("favorites", "recently_played", "manual_playlists"), HomeSectionSelection.toggle(HomeSectionSelection.normalize(saved), "manual_playlists", true))
        assertEquals(listOf("recently_played"), HomeSectionSelection.toggle(HomeSectionSelection.normalize(saved), "favorites", false))
        assertEquals(saved.take(1), HomeSectionSelection.toggle(saved.take(1), "unknown", true))
    }

    @Test
    fun homeSectionReorderingHonorsBoundaries() {
        val sections = listOf("favorites", "recently_played", "manual_playlists")
        assertEquals(listOf("recently_played", "favorites", "manual_playlists"), HomeSectionSelection.move(sections, "recently_played", -1))
        assertEquals(sections, HomeSectionSelection.move(sections, "favorites", -1))
        assertEquals(sections, HomeSectionSelection.move(sections, "missing", 1))
    }
}
