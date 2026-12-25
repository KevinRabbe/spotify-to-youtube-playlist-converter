package com.kevin.personalmusic

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Turns connection failures into words that say what to check. */
internal object ConnectionErrors {
    const val SERVER_NOT_FOUND = "Can't find your music server. Is Tailscale connected on this phone?"
    const val SERVER_NOT_ANSWERING = "Your music server isn't answering. Is the PC on and the server running?"

    fun message(error: Throwable, fallback: String): String {
        val causes = generateSequence(error) { it.cause }.take(5).toList()
        return when {
            causes.any { it is UnknownHostException } -> SERVER_NOT_FOUND
            causes.any { it is ConnectException || it is SocketTimeoutException || it is NoRouteToHostException } -> SERVER_NOT_ANSWERING
            else -> error.message ?: fallback
        }
    }
}

/** Routine confirmations leave the screen again; anything that needs attention stays. */
internal object StatusLinePolicy {
    const val VISIBLE_MS = 5_000L
    private val routine = Regex("(Connected|Signed in|Reconnected|Library refreshed)( · [\\d,.]+ tracks?)?|Playing from .*|(Added|Removed) .* (to|from) favorites\\.")

    fun isRoutine(message: CharSequence): Boolean = routine.matches(message)
}

/** Where the phone's back gesture leads inside the app; null leaves the app. */
internal object BackNavigationPolicy {
    fun previous(destination: String, audioSettingsOrigin: String): String? = when (destination) {
        "home" -> null
        "queue" -> "now_playing"
        "audio_settings" -> audioSettingsOrigin
        "playlist_editor" -> "playlists"
        "customize_home", "statistics" -> "account"
        else -> "home"
    }
}
