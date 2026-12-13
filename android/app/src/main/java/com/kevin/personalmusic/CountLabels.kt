package com.kevin.personalmusic

internal object CountLabels {
    fun of(count: Int, singular: String, plural: String = "${singular}s"): String =
        "${count.coerceAtLeast(0)} ${if (count == 1) singular else plural}"

    fun tracks(count: Int): String = of(count, "track")
    fun favorites(count: Int): String = of(count, "favorite", "favorites")
    fun playlists(count: Int): String = of(count, "playlist")
    fun matchingTracks(count: Int): String = "${count.coerceAtLeast(0)} matching ${if (count == 1) "track" else "tracks"}"
}
