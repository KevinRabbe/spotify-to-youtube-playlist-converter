package com.kevin.personalmusic

internal data class EqualizerSettings(val enabled: Boolean, val levelsMillibels: List<Int>)

/** Five stable app-controlled filter bands processed consistently for streamed and offline audio. */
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

}
