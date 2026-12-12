package com.kevin.personalmusic

import android.app.KeyguardManager
import android.content.Context
import androidx.test.uiautomator.UiDevice
import java.io.File
import org.junit.Assume.assumeFalse

/** Resets only the isolated .qa application package used by emulator instrumentation. */
internal fun clearQaAppState(context: Context) {
    listOf("server_config", "device_state", "secure_session", "playback_audio", "offline_preferences", "qa_crash_test", "qa_transfer_process_death")
        .forEach { name -> context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
    context.deleteDatabase("offline_library.db")
    listOf("offline-audio", "offline-artwork").forEach { name -> File(context.filesDir, name).deleteRecursively() }
}

/** Wakes and dismisses only a swipe-only test keyguard; never enters a credential. */
internal fun wakeAndUnlockUncredentialedDevice(context: Context, device: UiDevice) {
    device.wakeUp()
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    if (keyguard.isKeyguardLocked) {
        assumeFalse("Automated UI must not attempt to unlock a credential-protected device", keyguard.isKeyguardSecure)
        device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5, device.displayWidth / 2, device.displayHeight / 5, 24)
    }
}
