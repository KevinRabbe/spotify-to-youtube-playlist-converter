package com.kevin.personalmusic

/** Account-saved Home shortcuts, restricted to collection IDs present in the current library. */
internal object HomeShortcutSelection {
    const val MAX_SHORTCUTS = 6
    val defaultIds = listOf("section:favorites", "section:recently_added")
    val sectionIds = listOf(
        "favorites", "recently_added", "recently_played", "frequently_played",
        "forgotten_favorites", "rarely_played", "unplayed_tracks",
    )

    fun available(manualIds: Collection<String>, smartIds: Collection<String>): Set<String> = buildSet {
        sectionIds.forEach { add("section:$it") }
        manualIds.filter(String::isNotBlank).forEach { add("manual:$it") }
        smartIds.filter(String::isNotBlank).forEach { add("smart:$it") }
    }

    fun normalize(saved: List<String>, available: Set<String>): List<String> = saved
        .filter { it in available }
        .distinct()
        .take(MAX_SHORTCUTS)

    fun toggle(current: List<String>, id: String, enabled: Boolean, available: Set<String>): List<String> {
        if (id !in available) return current
        return when {
            enabled && id !in current && current.size < MAX_SHORTCUTS -> current + id
            !enabled -> current.filterNot { it == id }
            else -> current
        }
    }
}
