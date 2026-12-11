package com.kevin.personalmusic

import java.time.LocalDate
import java.time.YearMonth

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
        if (minutes == 0L) return "${safe / 1000L} sec"
        return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    }

    fun barHeightPermille(value: Long, maximum: Long): Int {
        if (value <= 0L || maximum <= 0L) return 0
        return (value.toDouble() / maximum.toDouble() * 1000.0).toInt().coerceIn(1, 1000)
    }

    fun bucketSequence(period: String, start: String, anchor: String): List<String> = runCatching {
        if (period == "30d") {
            val first = LocalDate.parse(start)
            val last = LocalDate.parse(anchor)
            generateSequence(first) { date -> date.plusDays(1).takeIf { !it.isAfter(last) } }
                .take(30).map(LocalDate::toString).toList()
        } else {
            val last = YearMonth.parse(anchor.take(7))
            val first = if (period == "12m") YearMonth.parse(start.take(7)) else last.minusMonths(11)
            generateSequence(first) { month -> month.plusMonths(1).takeIf { !it.isAfter(last) } }
                .take(12).map(YearMonth::toString).toList()
        }
    }.getOrDefault(emptyList())
}
