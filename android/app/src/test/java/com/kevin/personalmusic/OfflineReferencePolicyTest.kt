package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineReferencePolicyTest {
    private val hashA = "a".repeat(64)
    private val hashB = "b".repeat(64)

    @Test
    fun keepsOnlyReferencesThatMatchCurrentContentIdentity() {
        assertTrue(OfflineReferencePolicy.matchesCurrentContent(hashA, 100, OfflineContentIdentity(hashA.uppercase(), 100)))
        assertFalse(OfflineReferencePolicy.matchesCurrentContent(hashA, 100, OfflineContentIdentity(hashB, 100)))
        assertFalse(OfflineReferencePolicy.matchesCurrentContent(hashA, 100, OfflineContentIdentity(hashA, 99)))
        assertFalse(OfflineReferencePolicy.matchesCurrentContent(hashA, 100, null))
    }

    @Test
    fun rejectsInvalidHashesAndUnknownSizes() {
        assertFalse(OfflineReferencePolicy.matchesCurrentContent("not-a-hash", 100, OfflineContentIdentity(hashA, 100)))
        assertFalse(OfflineReferencePolicy.matchesCurrentContent(hashA, 0, OfflineContentIdentity(hashA, 100)))
        assertFalse(OfflineReferencePolicy.matchesCurrentContent(hashA, 100, OfflineContentIdentity(hashA, 0)))
    }

    @Test
    fun identifiesRemovedPlaylistTracksWithoutTouchingRetainedTracks() {
        assertEquals(setOf("removed", "also-removed"), OfflineReferencePolicy.removedPlaylistTrackIds(
            setOf("retained", "removed", "also-removed"), setOf("retained", "new")
        ))
        assertTrue(OfflineReferencePolicy.removedPlaylistTrackIds(setOf("retained"), setOf("retained")).isEmpty())
    }
}
