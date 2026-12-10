package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeShortcutSelectionTest {
    @Test
    fun availableShortcutsAreAccountLibraryCollections() {
        val available = HomeShortcutSelection.available(listOf("local-1"), listOf("smart-1"))
        assertTrue("section:favorites" in available)
        assertTrue("manual:local-1" in available)
        assertTrue("smart:smart-1" in available)
        assertFalse("manual:other-user-playlist" in available)
    }

    @Test
    fun normalizeDropsUnknownDuplicatesAndExcessShortcutsInOrder() {
        val available = HomeShortcutSelection.available(listOf("local-1"), emptyList())
        val saved = listOf("section:favorites", "manual:local-1", "section:favorites", "manual:other") +
            HomeShortcutSelection.sectionIds.map { "section:$it" }
        val normalized = HomeShortcutSelection.normalize(saved, available)
        assertEquals(HomeShortcutSelection.MAX_SHORTCUTS, normalized.size)
        assertEquals(listOf("section:favorites", "manual:local-1", "section:recently_added", "section:recently_played", "section:frequently_played", "section:forgotten_favorites"), normalized)
    }

    @Test
    fun toggleAddsAvailableShortcutRemovesExistingAndHonorsLimit() {
        val available = HomeShortcutSelection.available(emptyList(), emptyList())
        val current = HomeShortcutSelection.sectionIds.take(HomeShortcutSelection.MAX_SHORTCUTS).map { "section:$it" }
        assertEquals(current, HomeShortcutSelection.toggle(current, "section:unplayed_tracks", true, available))
        assertEquals(current.drop(1), HomeShortcutSelection.toggle(current, current.first(), false, available))
        assertEquals(current, HomeShortcutSelection.toggle(current, "manual:missing", true, available))
    }
}
