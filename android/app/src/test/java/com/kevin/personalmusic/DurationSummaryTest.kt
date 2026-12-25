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
    fun longTotalsUseHoursAndMinutes() {
        assertEquals("3h 8m", DurationSummary.fromSeconds(listOf(11_304)).label)
        assertEquals("1h 0m", DurationSummary.fromSeconds(listOf(3_600)).label)
        assertEquals("59:59", DurationSummary.fromSeconds(listOf(3_599)).label)
    }

    @Test
    fun emptyCollectionHasNoDurationClaim() {
        assertEquals("—", DurationSummary.fromSeconds(emptyList()).label)
    }
}
