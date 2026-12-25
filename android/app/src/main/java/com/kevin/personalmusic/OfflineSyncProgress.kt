package com.kevin.personalmusic

/** Small, UI-independent progress model shared by foreground and background offline sync. */
data class OfflineSyncProgress(val percent: Int?, val message: String) {
    companion object {
        fun fromBytes(done: Long, total: Long): OfflineSyncProgress {
            val percent = if (total <= 0L) null else
                (done.coerceIn(0L, total).toDouble() / total.toDouble() * 100.0).toInt().coerceIn(0, 100)
            val message = percent?.let { "Downloading offline music · $it%" } ?: "Downloading offline music"
            return OfflineSyncProgress(percent, message)
        }
    }
}

/** Limits notification churn to the first update, a track change, or a displayed percent change. */
class OfflineSyncProgressTracker {
    private var hasPublished = false
    private var track = ""
    private var percent: Int? = null

    fun shouldPublish(trackTitle: String, progress: OfflineSyncProgress): Boolean {
        val changed = !hasPublished || trackTitle != track || progress.percent != percent
        if (changed) {
            hasPublished = true
            track = trackTitle
            percent = progress.percent
        }
        return changed
    }
}

internal object OfflineSyncStatusPolicy {
    const val FAILURE_MESSAGE = "Offline sync did not finish and will try again"

    fun failurePreferenceKey(accountId: String): String = "background_sync_failed:$accountId"
    /** Plays the server did not take are reported separately; they do not mean offline music failed to sync. */
    fun rejectedPlaysMessage(count: Int): String? =
        if (count > 0) "${CountLabels.of(count, "play")} not synced, kept on this phone" else null
}
