package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationSummaryTest {
    @Test
    fun aggregatesOnlyKnownDurationsAndReportsMissingCoverage() {
        val summary = DurationSummary.fromSeconds(listOf(60, 0, 150, -1))
        assertEquals(210L, summary.totalKnownSeconds)
        assertEquals(2, summary.knownTrackCount)
        assertEquals(2, summary.unknownTrackCount)
        assertEquals("3:30 known · Duration missing for 2 tracks", summary.label)
    }

    @Test
    fun reportsUnknownWhenEveryDurationIsMissing() {
        val summary = DurationSummary.fromSeconds(listOf(0, -8))
        assertEquals(0L, summary.totalKnownSeconds)
        assertEquals("Duration unknown for 2 tracks", summary.label)
    }

    @Test
    fun emptyCollectionHasNoDurationClaim() {
        assertEquals("—", DurationSummary.fromSeconds(emptyList()).label)
    }
}
