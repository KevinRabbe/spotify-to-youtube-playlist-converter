package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageUsagePresentationTest {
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
