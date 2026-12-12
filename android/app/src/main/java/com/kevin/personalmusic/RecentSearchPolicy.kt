package com.kevin.personalmusic

import java.util.Locale

/** Account-local recent query ordering and retention policy for global search. */
internal object RecentSearchPolicy {
    const val DEFAULT_LIMIT = 8

    fun add(current: List<String>, query: String, limit: Int = DEFAULT_LIMIT): List<String> {
        if (limit <= 0) return emptyList()
        val normalized = query.trim()
        if (normalized.isEmpty()) return current.map(String::trim).filter(String::isNotEmpty).distinctIgnoreCase().take(limit)
        return (listOf(normalized) + current.map(String::trim).filter(String::isNotEmpty))
            .distinctIgnoreCase()
            .take(limit)
    }

    fun remove(current: List<String>, query: String): List<String> =
        current.filterNot { it.equals(query, ignoreCase = true) }

    private fun List<String>.distinctIgnoreCase(): List<String> {
        val seen = mutableSetOf<String>()
        return filter { seen.add(it.lowercase(Locale.ROOT)) }
    }
}
