package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibrarySwipePolicyTest {
    @Test
    fun deliberateHorizontalSwipesMapToFavoriteAndRemoveDirections() {
        assertEquals(LibrarySwipeDirection.RIGHT, LibrarySwipePolicy.direction(120, 10, 72))
        assertEquals(LibrarySwipeDirection.LEFT, LibrarySwipePolicy.direction(-120, 10, 72))
    }

    @Test
    fun shortAndMostlyVerticalMovementsDoNotTriggerLibraryActions() {
        assertNull(LibrarySwipePolicy.direction(71, 0, 72))
        assertNull(LibrarySwipePolicy.direction(100, 80, 72))
        assertNull(LibrarySwipePolicy.direction(0, 140, 72))
    }
}
