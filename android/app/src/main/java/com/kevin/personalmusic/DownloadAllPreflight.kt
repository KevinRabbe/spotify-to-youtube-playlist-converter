package com.kevin.personalmusic

/** Hash-aware summary shown before the user starts a whole-library transfer. */
internal data class DownloadAllPreflight(
    val selectedTracks: Int,
    val eligibleTracks: Int,
    val alreadyVerifiedTracks: Int,
    val tracksToDownload: Int,
    val additionalUniqueFiles: Int,
    val additionalUniqueBytes: Long,
    val skippedWithoutManifest: Int,
    val deviceFreeBytes: Long,
)

internal object DownloadAllPreflightPolicy {
    private val sha256 = Regex("[a-fA-F0-9]{64}")

    fun calculate(tracks: List<Track>, verifiedOfflineTrackIds: Set<String>, deviceFreeBytes: Long): DownloadAllPreflight {
        val eligible = tracks.filter { it.contentSha256.matches(sha256) && it.byteSize > 0 }
        val verified = eligible.filter { it.id in verifiedOfflineTrackIds }
        val alreadyPresentHashes = verified.mapTo(mutableSetOf()) { it.contentSha256.lowercase() }
        val missing = eligible.filterNot { it.id in verifiedOfflineTrackIds }
        val additionalFiles = missing
            .filterNot { it.contentSha256.lowercase() in alreadyPresentHashes }
            .groupBy { it.contentSha256.lowercase() }
        return DownloadAllPreflight(
            selectedTracks = tracks.size,
            eligibleTracks = eligible.size,
            alreadyVerifiedTracks = verified.size,
            tracksToDownload = missing.size,
            additionalUniqueFiles = additionalFiles.size,
            additionalUniqueBytes = additionalFiles.values.sumOf { candidates -> candidates.maxOf { it.byteSize } },
            skippedWithoutManifest = tracks.size - eligible.size,
            deviceFreeBytes = deviceFreeBytes.coerceAtLeast(0L),
        )
    }
}
