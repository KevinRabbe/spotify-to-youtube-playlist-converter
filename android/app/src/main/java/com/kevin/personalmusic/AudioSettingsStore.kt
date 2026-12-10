package com.kevin.personalmusic

import android.content.Context

internal object AudioSettingsStore {
    private const val PREFERENCES = "playback_audio"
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
