package com.kevin.personalmusic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.onElement
import androidx.test.uiautomator.textAsString
import androidx.test.uiautomator.uiAutomator
import androidx.test.uiautomator.watcher.PermissionDialog
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Intent
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityUiTest {
    @Test
    fun freshInstallShowsSecureServerSignInAndOfflineEntry() = uiAutomator {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        clearQaAppState(context)
        device.pressHome()
        watchFor(PermissionDialog) { clickAllow() }
        startActivityIntent(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

        onElement { textAsString() == "Connect to your music server" }
        onElement { textAsString() == "Use the private HTTPS address provided by your VPN." }
        onElement { textAsString() == "Connect and sign in" }
        onElement { textAsString() == "Open downloaded music offline" }.click()
        onElement { textAsString() == "No saved account is available for offline music." }
        onElement { textAsString() == "Connect and sign in" }
    }

}
