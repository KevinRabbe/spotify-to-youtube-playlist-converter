package com.kevin.personalmusic

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Small view helpers and the approved website-aligned mobile palette. */
internal object AndroidUi {
    const val CANVAS = 0xFF11161D.toInt()
    const val NAV_PANEL = 0xFF1E252E.toInt()
    const val CONTENT = 0xFF1B222A.toInt()
    const val CONTROL = 0xFF28323D.toInt()
    const val ACTIVE = 0xFF364E4B.toInt()
    const val CURRENT = 0xFF263B39.toInt()
    const val PRIMARY_TEXT = 0xFFE2E8F0.toInt()
    const val SECONDARY_TEXT = 0xFF94A3B8.toInt()
    const val ACCENT = 0xFF93C5B7.toInt()
    const val ON_ACCENT = 0xFF182622.toInt()
    const val BORDER = 0xFF38434F.toInt()

    fun label(context: Context, value: CharSequence, sizeSp: Float = 14f, color: Int = PRIMARY_TEXT, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    fun card(context: Context, color: Int = CONTENT, radiusDp: Float = 12f): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
        background = rounded(color, dp(context, radiusDp).toFloat())
    }

    fun action(context: Context, title: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        label(context, title, 14f, if (primary) ON_ACCENT else PRIMARY_TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(context, 42)
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
            background = rounded(if (primary) ACCENT else CONTROL, dp(context, 9).toFloat())
            isClickable = true
            isFocusable = true
            contentDescription = title
            setOnClickListener { onClick() }
        }

    fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(BORDER)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)).apply {
            topMargin = dp(context, 8)
            bottomMargin = dp(context, 8)
        }
    }

    fun rounded(color: Int, radiusPx: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx
    }

    fun dp(context: Context, value: Number): Int = (value.toFloat() * context.resources.displayMetrics.density).toInt()

    fun duration(seconds: Long): String {
        if (seconds <= 0L) return "—"
        val minutes = seconds / 60
        val remainder = seconds % 60
        return "$minutes:${remainder.toString().padStart(2, '0')}"
    }

    /** Totals read as hours and minutes once they pass an hour; single tracks keep m:ss. */
    fun totalDuration(seconds: Long): String {
        val hours = seconds / 3_600
        return if (hours > 0) "${hours}h ${seconds % 3_600 / 60}m" else duration(seconds)
    }

    fun bytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format(Locale.ROOT, "%.0f MB", bytes / (1024.0 * 1024))
        bytes >= 1024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
