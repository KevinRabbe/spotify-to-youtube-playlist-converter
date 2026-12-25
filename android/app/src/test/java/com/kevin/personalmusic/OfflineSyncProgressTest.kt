package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineSyncProgressTest {
    @Test
    fun reportsBoundedIntegerProgressAndReadableNotificationText() {
        assertEquals(OfflineSyncProgress(0, "Downloading offline music · 0%"), OfflineSyncProgress.fromBytes(0, 100))
        assertEquals(OfflineSyncProgress(37, "Downloading offline music · 37%"), OfflineSyncProgress.fromBytes(37, 100))
        assertEquals(OfflineSyncProgress(100, "Downloading offline music · 100%"), OfflineSyncProgress.fromBytes(120, 100))
        assertEquals(OfflineSyncProgress(100, "Downloading offline music · 100%"), OfflineSyncProgress.fromBytes(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(OfflineSyncProgress(0, "Downloading offline music · 0%"), OfflineSyncProgress.fromBytes(-10, 100))
    }

    @Test
    fun unknownOrEmptyTransfersUseIndeterminateProgress() {
        listOf(0L, -1L).forEach { total ->
            val progress = OfflineSyncProgress.fromBytes(20, total)
            assertNull(progress.percent)
            assertEquals("Downloading offline music", progress.message)
        }
    }

    @Test
    fun notificationUpdatesAreLimitedToDisplayedProgressOrTrackChanges() {
        val tracker = OfflineSyncProgressTracker()
        val initial = OfflineSyncProgress.fromBytes(10, 1_000)
        assertEquals(true, tracker.shouldPublish("same title", initial))
        assertEquals(false, tracker.shouldPublish("same title", OfflineSyncProgress.fromBytes(11, 1_000)))
        assertEquals(true, tracker.shouldPublish("same title", OfflineSyncProgress.fromBytes(20, 1_000)))
        assertEquals(true, tracker.shouldPublish("next track", OfflineSyncProgress.fromBytes(0, 100)))
        assertEquals(false, tracker.shouldPublish("next track", OfflineSyncProgress.fromBytes(1, 1_000)))
    }

    @Test
    fun backgroundFailurePreferenceKeysAreIsolatedByAccount() {
        assertEquals("background_sync_failed:account-a", OfflineSyncStatusPolicy.failurePreferenceKey("account-a"))
        assertEquals("background_sync_failed:account-b", OfflineSyncStatusPolicy.failurePreferenceKey("account-b"))
        assertEquals(false, OfflineSyncStatusPolicy.failurePreferenceKey("account-a") == OfflineSyncStatusPolicy.failurePreferenceKey("account-b"))
    }

    @Test
    fun rejectedPlaysHaveTheirOwnShortMessage() {
        assertEquals(null, OfflineSyncStatusPolicy.rejectedPlaysMessage(0))
        assertEquals("1 play not synced, kept on this phone", OfflineSyncStatusPolicy.rejectedPlaysMessage(1))
        assertEquals("12 plays not synced, kept on this phone", OfflineSyncStatusPolicy.rejectedPlaysMessage(12))
    }
}
