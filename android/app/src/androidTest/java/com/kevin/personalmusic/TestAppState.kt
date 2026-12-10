package com.kevin.personalmusic

import android.content.Context
import java.io.File

/** Resets only the isolated .qa application package used by emulator instrumentation. */
internal fun clearQaAppState(context: Context) {
    listOf("server_config", "device_state", "secure_session", "playback_audio", "offline_preferences", "qa_crash_test", "qa_transfer_process_death")
        .forEach { name -> context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
    context.deleteDatabase("offline_library.db")
    listOf("offline-audio", "offline-artwork").forEach { name -> File(context.filesDir, name).deleteRecursively() }
}
