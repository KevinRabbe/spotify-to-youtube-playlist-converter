package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkScalingTest {
    @Test
    fun largeCoversAreReducedButStillFillTheTile() {
        assertEquals(8, ArtworkScaling.sampleSize(1400, 1400, 140))
        assertEquals(4, ArtworkScaling.sampleSize(1280, 720, 140))
        assertEquals(1, ArtworkScaling.sampleSize(1280, 720, 900))
    }

    @Test
    fun smallCoversKeepTheirSize() {
        assertEquals(1, ArtworkScaling.sampleSize(100, 100, 140))
        assertEquals(1, ArtworkScaling.sampleSize(1, 1, 0))
    }
}
