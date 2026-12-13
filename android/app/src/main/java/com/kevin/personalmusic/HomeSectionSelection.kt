package com.kevin.personalmusic

/** Account Home sections supported by the server's shared Home preferences API. */
internal object HomeSectionSelection {
    val ids = listOf(
        "recently_played", "favorites", "recently_added", "manual_playlists",
        "forgotten_favorites", "frequently_played", "rarely_played", "unplayed_tracks", "smart_playlists",
    )
    val offlineDefaults = ids.filterNot { it == "smart_playlists" }
    val ruleIds = listOf(
        "recently_played", "favorites", "recently_added", "frequently_played",
        "forgotten_favorites", "rarely_played", "unplayed_tracks",
    )

    fun normalize(sections: List<String>): List<String> = sections.filter { it in ids }.distinct()

    fun toggle(sections: List<String>, id: String, enabled: Boolean): List<String> {
        if (id !in ids) return sections
        return when {
            enabled && id !in sections -> sections + id
            !enabled -> sections.filterNot { it == id }
            else -> sections
        }
    }

    fun move(sections: List<String>, id: String, delta: Int): List<String> {
        val index = sections.indexOf(id)
        val destination = index + delta
        if (index !in sections.indices || destination !in sections.indices) return sections
        return sections.toMutableList().apply { add(destination, removeAt(index)) }
    }
}
