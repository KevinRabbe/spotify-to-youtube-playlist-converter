package com.kevin.personalmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class AppMessagesTest {
    @Test
    fun connectionFailuresSayWhatToCheck() {
        val unresolved = UnknownHostException("Unable to resolve host \"desktop.example.ts.net\"")
        assertEquals(ConnectionErrors.SERVER_NOT_FOUND, ConnectionErrors.message(unresolved, "fallback"))
        assertEquals(ConnectionErrors.SERVER_NOT_FOUND, ConnectionErrors.message(IOException("wrapped", unresolved), "fallback"))
        assertEquals(ConnectionErrors.SERVER_NOT_ANSWERING, ConnectionErrors.message(ConnectException("refused"), "fallback"))
        assertEquals(ConnectionErrors.SERVER_NOT_ANSWERING, ConnectionErrors.message(SocketTimeoutException(), "fallback"))
    }

    @Test
    fun otherFailuresKeepTheirOwnMessage() {
        assertEquals("Wrong password.", ConnectionErrors.message(IOException("Wrong password."), "fallback"))
        assertEquals("fallback", ConnectionErrors.message(IOException(), "fallback"))
    }

    @Test
    fun onlyRoutineConfirmationsDisappear() {
        listOf("Connected", "Connected · 50 tracks", "Signed in · 1 track", "Library refreshed · 50 tracks", "Playing from Library", "Added Closer to favorites.")
            .forEach { assertTrue(it, StatusLinePolicy.isRoutine(it)) }
        listOf(
            "Connected · 50 tracks · 12 plays not synced, kept on this phone",
            "Signed in · 50 tracks · Offline sync did not finish and will try again",
            ConnectionErrors.SERVER_NOT_FOUND,
            "Downloading track 1 of 50 · Closer…",
        ).forEach { assertFalse(it, StatusLinePolicy.isRoutine(it)) }
    }

    @Test
    fun backReturnsThroughTheAppBeforeLeavingIt() {
        assertEquals("now_playing", BackNavigationPolicy.previous("queue", "now_playing"))
        assertEquals("account", BackNavigationPolicy.previous("audio_settings", "account"))
        assertEquals("home", BackNavigationPolicy.previous("library", "now_playing"))
        assertNull(BackNavigationPolicy.previous("home", "now_playing"))
    }
}
