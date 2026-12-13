package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchPolicyTest {
    @Test
    fun newestSearchMovesToFrontAndDuplicatesIgnoreCase() {
        assertEquals(
            listOf("EVENING DRIVE", "Morning", "Archive"),
            RecentSearchPolicy.add(listOf("Morning", "evening drive", "Archive"), "  EVENING DRIVE  "),
        )
    }

    @Test
    fun blankSearchDoesNotCreateAnEntryAndHistoryIsBounded() {
        var history: List<String> = emptyList()
        for (value in 1..10) history = RecentSearchPolicy.add(history, "Search $value")
        assertEquals((10 downTo 3).map { "Search $it" }, history)
        assertEquals(history, RecentSearchPolicy.add(history, "  "))
    }

    @Test
    fun removeClearsOnlyTheSelectedQueryRegardlessOfCase() {
        assertEquals(listOf("Other"), RecentSearchPolicy.remove(listOf("First", "Other"), "first"))
    }
}
