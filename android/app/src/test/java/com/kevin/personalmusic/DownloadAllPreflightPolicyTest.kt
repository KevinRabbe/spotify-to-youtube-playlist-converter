package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadAllPreflightPolicyTest {
    @Test
    fun countsVerifiedTracksAndOnlyAdditionalUniqueAudioBytes() {
        val sharedHash = "a".repeat(64)
        val newHash = "b".repeat(64)
        val tracks = listOf(
            track("verified", sharedHash, 10),
            track("duplicate", sharedHash, 10),
            track("new-audio", newHash, 30),
            track("unknown", "", 0),
        )

        val result = DownloadAllPreflightPolicy.calculate(tracks, setOf("verified"), deviceFreeBytes = 100)

        assertEquals(4, result.selectedTracks)
        assertEquals(3, result.eligibleTracks)
        assertEquals(1, result.alreadyVerifiedTracks)
        assertEquals(2, result.tracksToDownload)
        assertEquals(1, result.additionalUniqueFiles)
        assertEquals(30L, result.additionalUniqueBytes)
        assertEquals(1, result.skippedWithoutManifest)
        assertEquals(100L, result.deviceFreeBytes)
    }

    @Test
    fun conservativelyCountsTheLargestDeclaredSizeForConflictingDuplicateHashes() {
        val hash = "c".repeat(64)
        val tracks = listOf(track("small", hash, 10), track("large", hash, 15))

        val result = DownloadAllPreflightPolicy.calculate(tracks, emptySet(), deviceFreeBytes = 0)

        assertEquals(1, result.additionalUniqueFiles)
        assertEquals(15L, result.additionalUniqueBytes)
        assertEquals(0L, result.deviceFreeBytes)
    }

    private fun track(id: String, hash: String, size: Long) = Track(id, id, "", "", 0, "", hash, size, false)
}
