package com.kevin.personalmusic

internal object DownloadsStoragePresentation {
    fun deviceSummary(
        downloadedTrackCount: Int,
        uniqueAudioFileCount: Int,
        uniqueAudioBytes: Long,
        appAvailableBytes: Long,
    ): String = "${CountLabels.tracks(downloadedTrackCount)} · ${AndroidUi.bytes(uniqueAudioBytes)} music · " +
        "${CountLabels.of(uniqueAudioFileCount, "unique audio file")} · ${AndroidUi.bytes(appAvailableBytes)} free in app storage"
}
