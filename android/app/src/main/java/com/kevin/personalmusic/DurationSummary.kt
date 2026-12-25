package com.kevin.personalmusic

data class DurationSummary(
    val totalKnownSeconds: Long,
    val knownTrackCount: Int,
    val unknownTrackCount: Int,
) {
    val label: String
        get() = when {
            unknownTrackCount > 0 && knownTrackCount > 0 ->
                "${AndroidUi.totalDuration(totalKnownSeconds)} known · Duration missing for ${CountLabels.tracks(unknownTrackCount)}"
            unknownTrackCount > 0 -> "Duration unknown for ${CountLabels.tracks(unknownTrackCount)}"
            knownTrackCount > 0 -> AndroidUi.totalDuration(totalKnownSeconds)
            else -> "—"
        }

    companion object {
        fun fromSeconds(values: Iterable<Long>): DurationSummary {
            var total = 0L
            var known = 0
            var unknown = 0
            values.forEach { seconds ->
                if (seconds > 0) {
                    total = if (Long.MAX_VALUE - total < seconds) Long.MAX_VALUE else total + seconds
                    known++
                } else unknown++
            }
            return DurationSummary(total, known, unknown)
        }
    }
}
