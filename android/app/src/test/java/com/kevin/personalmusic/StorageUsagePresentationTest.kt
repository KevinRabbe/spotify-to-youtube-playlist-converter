package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageUsagePresentationTest {
    @Test
    fun downloadsScreenSeparatesLocalMusicAndAvailableAppSpace() {
        val text = DownloadsStoragePresentation.deviceSummary(
            downloadedTrackCount = 3,
            uniqueAudioFileCount = 2,
            uniqueAudioBytes = 2L * 1024 * 1024,
            appAvailableBytes = 512L * 1024 * 1024,
        )
        assertEquals("3 tracks · 2 MB music · 2 unique audio files · 512 MB free in app storage", text)
    }

    @Test
    fun unlimitedAccountShowsOnlyItsOwnContributedStorage() {
        val text = StorageUsagePresentation.summary(StorageUsageSnapshot(2L * 1024 * 1024, null, null))
        assertEquals("2 MB contributed · no individual limit", text)
    }

    @Test
    fun limitedAccountShowsUsageQuotaAndRemainingAllowance() {
        val text = StorageUsagePresentation.summary(
            StorageUsageSnapshot(2L * 1024 * 1024, 5L * 1024 * 1024, 3L * 1024 * 1024),
        )
        assertEquals("2 MB of 5 MB · 3 MB remaining", text)
    }
}
