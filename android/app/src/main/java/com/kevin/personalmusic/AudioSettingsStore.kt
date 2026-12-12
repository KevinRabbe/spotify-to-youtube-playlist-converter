package com.kevin.personalmusic

import android.content.Context

internal object AudioSettingsStore {
    internal const val PREFERENCES = "playback_audio"
    internal const val SETTINGS_KEY = "equalizer_settings"

    fun read(context: Context): EqualizerSettings {
        val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        return EqualizerPolicy.decodeSettings(preferences.getString(SETTINGS_KEY, null))
    }

    fun write(context: Context, settings: EqualizerSettings) {
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString(SETTINGS_KEY, EqualizerPolicy.encodeSettings(settings))
            .apply()
    }
}

internal object PlaybackVolumePolicy {
    const val DEFAULT = 1f
    const val MAX_PROGRESS = 100

    fun sanitize(value: Float): Float = if (value.isFinite()) value.coerceIn(0f, 1f) else DEFAULT
    fun progress(value: Float): Int = (sanitize(value) * MAX_PROGRESS).toInt()
    fun volume(progress: Int): Float = progress.coerceIn(0, MAX_PROGRESS) / MAX_PROGRESS.toFloat()
    fun label(value: Float): String = "${progress(value)}%"
}

internal object PlaybackVolumeStore {
    private const val PREFERENCES = "playback_audio"
    internal const val VOLUME_KEY = "playback_volume"

    fun read(context: Context): Float = PlaybackVolumePolicy.sanitize(
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getFloat(VOLUME_KEY, PlaybackVolumePolicy.DEFAULT),
    )

    fun write(context: Context, volume: Float) {
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putFloat(VOLUME_KEY, PlaybackVolumePolicy.sanitize(volume))
            .apply()
    }
}

internal object CrossfadeSettingsStore {
    internal const val DURATION_KEY = "crossfade_duration_ms"

    fun read(context: Context): Int = CrossfadePolicy.sanitize(
        context.applicationContext.getSharedPreferences(AudioSettingsStore.PREFERENCES, Context.MODE_PRIVATE)
            .getInt(DURATION_KEY, CrossfadePolicy.DEFAULT_DURATION_MS),
    )

    fun write(context: Context, durationMs: Int) {
        context.applicationContext.getSharedPreferences(AudioSettingsStore.PREFERENCES, Context.MODE_PRIVATE).edit()
            .putInt(DURATION_KEY, CrossfadePolicy.sanitize(durationMs))
            .apply()
    }
}
