package com.kevin.personalmusic

/** Labels and formatting rules for the account-scoped activity view. */
internal object StatisticsPresentationModel {
    val periods = listOf("30d", "12m", "all")
    val metrics = listOf("listened_ms", "meaningful_plays", "plays")

    fun periodLabel(period: String): String = when (period) {
        "30d" -> "30 days"
        "12m" -> "12 months"
        "all" -> "All time"
        else -> "Unknown period"
    }

    fun metricLabel(metric: String): String = when (metric) {
        "listened_ms" -> "Listening time"
        "meaningful_plays" -> "Meaningful plays"
        "plays" -> "Starts"
        else -> "Activity"
    }

    fun metricValue(value: Long, metric: String): String {
        val safe = value.coerceAtLeast(0L)
        if (metric != "listened_ms") return safe.toString()
        val minutes = safe / 60_000L
        return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    }
}
