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

/** Maps Android's media-stream steps (which differ per phone and output) to a percentage. */
internal object PhoneVolumePolicy {
    fun percent(volume: Int, min: Int, max: Int): Int {
        if (max <= min) return 0
        return Math.round((volume.coerceIn(min, max) - min) * 100f / (max - min))
    }

    fun label(volume: Int, min: Int, max: Int): String = "Phone volume · ${percent(volume, min, max)}%"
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
