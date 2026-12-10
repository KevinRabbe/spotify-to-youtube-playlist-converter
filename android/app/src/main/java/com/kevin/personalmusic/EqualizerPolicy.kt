package com.kevin.personalmusic

import kotlin.math.ln

internal data class EqualizerSettings(val enabled: Boolean, val levelsMillibels: List<Int>)

/** Five stable app controls mapped onto the band layout exposed by the active Android output. */
internal object EqualizerPolicy {
    val targetFrequenciesHz = listOf(60, 250, 1_000, 4_000, 16_000)
    val labels = listOf("Bass · 60 Hz", "Low mids · 250 Hz", "Mids · 1 kHz", "High mids · 4 kHz", "Treble · 16 kHz")
    const val MIN_MILLIBELS = -1_200
    const val MAX_MILLIBELS = 1_200
    const val STEP_MILLIBELS = 10

    val presets: Map<String, List<Int>> = linkedMapOf(
        "Flat" to listOf(0, 0, 0, 0, 0),
        "Bass" to listOf(500, 300, 0, -100, -100),
        "Vocal" to listOf(-200, -100, 300, 200, -100),
        "Treble" to listOf(-100, -100, 0, 300, 500),
    )

    fun sanitize(levelsMillibels: List<Int>): List<Int> =
        List(targetFrequenciesHz.size) { index -> levelsMillibels.getOrElse(index) { 0 }.coerceIn(MIN_MILLIBELS, MAX_MILLIBELS) }

    fun encodeSettings(settings: EqualizerSettings): String =
        (if (settings.enabled) "1" else "0") + "|" + sanitize(settings.levelsMillibels).joinToString(",")

    fun decodeSettings(value: String?): EqualizerSettings {
        val parts = value.orEmpty().split('|', limit = 2)
        val enabled = parts.firstOrNull() == "1"
        val levels = parts.getOrNull(1).orEmpty().split(',').mapNotNull { it.toIntOrNull() }
        return EqualizerSettings(enabled, sanitize(levels))
    }

    fun levelsForBands(
        targetLevelsMillibels: List<Int>,
        actualFrequenciesHz: List<Int>,
        actualMinimumMillibels: Int,
        actualMaximumMillibels: Int,
    ): List<Int> {
        if (actualFrequenciesHz.isEmpty()) return emptyList()
        val source = sanitize(targetLevelsMillibels)
        val min = minOf(actualMinimumMillibels, actualMaximumMillibels)
        val max = maxOf(actualMinimumMillibels, actualMaximumMillibels)
        return actualFrequenciesHz.map { frequency ->
            val safeFrequency = frequency.coerceAtLeast(1)
            val position = targetFrequenciesHz.indexOfFirst { it >= safeFrequency }
            when {
                position < 0 -> source.last().coerceIn(min, max)
                position == 0 -> source.first().coerceIn(min, max)
                else -> {
                    val lowFrequency = targetFrequenciesHz[position - 1]
                    val highFrequency = targetFrequenciesHz[position]
                    val fraction = (ln(safeFrequency.toDouble()) - ln(lowFrequency.toDouble())) /
                        (ln(highFrequency.toDouble()) - ln(lowFrequency.toDouble()))
                    (source[position - 1] + (source[position] - source[position - 1]) * fraction)
                        .toInt().coerceIn(min, max)
                }
            }
        }
    }
}

internal interface SessionEqualizerEffect {
    val centerFrequenciesHz: List<Int>
    val minimumMillibels: Int
    val maximumMillibels: Int
    var enabled: Boolean
    fun setBandLevel(index: Int, levelMillibels: Int)
    fun release()
}

internal fun interface SessionEqualizerFactory {
    fun create(audioSessionId: Int): SessionEqualizerEffect
}

/** Rebinds and releases Android output effects as Media3's audio session changes. */
internal class SessionEqualizerController(private val factory: SessionEqualizerFactory) {
    private var audioSessionId = 0
    private var settings = EqualizerSettings(enabled = false, levelsMillibels = EqualizerPolicy.presets.getValue("Flat"))
    private var effect: SessionEqualizerEffect? = null

    fun updateSession(newAudioSessionId: Int): Boolean {
        if (newAudioSessionId != audioSessionId) {
            releaseEffect()
            audioSessionId = newAudioSessionId
        }
        return applySettings()
    }

    fun updateSettings(newSettings: EqualizerSettings): Boolean {
        settings = newSettings.copy(levelsMillibels = EqualizerPolicy.sanitize(newSettings.levelsMillibels))
        return applySettings()
    }

    fun release() {
        releaseEffect()
        audioSessionId = 0
    }

    private fun applySettings(): Boolean {
        if (!settings.enabled || audioSessionId <= 0) {
            releaseEffect()
            return true
        }
        return try {
            val active = effect ?: factory.create(audioSessionId).also { effect = it }
            val levels = EqualizerPolicy.levelsForBands(
                settings.levelsMillibels,
                active.centerFrequenciesHz,
                active.minimumMillibels,
                active.maximumMillibels,
            )
            levels.forEachIndexed(active::setBandLevel)
            active.enabled = true
            true
        } catch (_: Exception) {
            releaseEffect()
            false
        }
    }

    private fun releaseEffect() {
        effect?.let { active ->
            runCatching { active.enabled = false }
            runCatching { active.release() }
        }
        effect = null
    }
}
