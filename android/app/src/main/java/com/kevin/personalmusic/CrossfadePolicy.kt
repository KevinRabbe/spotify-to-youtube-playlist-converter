package com.kevin.personalmusic

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal data class CrossfadeGains(val outgoing: Float, val incoming: Float)
internal enum class CrossfadeTickAction { ADVANCE, HOLD_FOR_BUFFERING, CANCEL }

/** Device-local crossfade bounds and equal-power envelope shared by service and tests. */
internal object CrossfadePolicy {
    const val DEFAULT_DURATION_MS = 0
    const val MAX_DURATION_MS = 8_000
    const val STEP_MS = 1_000

    fun sanitize(durationMs: Int): Int = (durationMs.coerceIn(0, MAX_DURATION_MS) / STEP_MS) * STEP_MS

    fun tickAction(playWhenReady: Boolean, isPlaying: Boolean): CrossfadeTickAction = when {
        !playWhenReady -> CrossfadeTickAction.CANCEL
        !isPlaying -> CrossfadeTickAction.HOLD_FOR_BUFFERING
        else -> CrossfadeTickAction.ADVANCE
    }

    fun gains(progress: Float): CrossfadeGains {
        val boundedProgress = progress.coerceIn(0f, 1f)
        if (boundedProgress == 0f) return CrossfadeGains(outgoing = 1f, incoming = 0f)
        if (boundedProgress == 1f) return CrossfadeGains(outgoing = 0f, incoming = 1f)
        val phase = boundedProgress * PI.toFloat() / 2f
        return CrossfadeGains(cos(phase), sin(phase))
    }

    fun label(durationMs: Int): String = when (val seconds = sanitize(durationMs) / 1_000) {
        0 -> "Off"
        else -> "$seconds sec"
    }
}
