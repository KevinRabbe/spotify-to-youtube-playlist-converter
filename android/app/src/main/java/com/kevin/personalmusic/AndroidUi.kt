package com.kevin.personalmusic

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Small view helpers and the approved website-aligned mobile palette. */
internal object AndroidUi {
    const val CANVAS = 0xFF11161D.toInt()
    const val NAV_PANEL = 0xFF171E26.toInt()
    const val CONTENT = 0xFF1B222A.toInt()
    const val CONTROL = 0xFF232D37.toInt()
    const val ACTIVE = 0xFF253A38.toInt()
    const val CURRENT = 0xFF253A38.toInt()
    const val PRIMARY_TEXT = 0xFFE2E8F0.toInt()
    const val SECONDARY_TEXT = 0xFFA2AFBF.toInt()
    const val ACCENT = 0xFF93C5B7.toInt()
    const val ON_ACCENT = 0xFF11231F.toInt()
    const val BORDER = 0xFF303B46.toInt()
    const val COLLECTION_TEAL_BG = 0xFF304B48.toInt()
    const val COLLECTION_TEAL_FG = 0xFFACD8CC.toInt()
    const val COLLECTION_GOLD_BG = 0xFF4B4032.toInt()
    const val COLLECTION_GOLD_FG = 0xFFD4BE9E.toInt()
    const val COLLECTION_VIOLET_BG = 0xFF3D3B50.toInt()
    const val COLLECTION_VIOLET_FG = 0xFFB9B5D5.toInt()
    const val ART_FALLBACK_BG = 0xFF29343F.toInt()
    const val ART_FALLBACK_FG = 0xFF90A2B3.toInt()

    fun label(context: Context, value: CharSequence, sizeSp: Float = 14f, color: Int = PRIMARY_TEXT, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    fun pageFrame(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(CANVAS)
    }

    fun pageTitle(context: Context, title: CharSequence): TextView = label(context, title, 26f, PRIMARY_TEXT, bold = true).apply {
        setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 12))
    }

    fun sectionHeader(context: Context, title: String, subtitle: String = ""): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 0), dp(context, 16), dp(context, 0), dp(context, 8))
        addView(label(context, title, 18f, bold = true))
        if (subtitle.isNotBlank()) addView(label(context, subtitle, 13f, SECONDARY_TEXT))
    }

    fun trackIdentity(context: Context, title: String, artist: String): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(context, title.ifBlank { "Untitled track" }, 14f, bold = true))
        addView(label(context, artist.ifBlank { "Unknown artist" }, 12f, SECONDARY_TEXT))
    }

    fun artworkFallback(context: Context, sizeDp: Int = 36): FrameLayout = FrameLayout(context).apply {
        val size = dp(context, sizeDp)
        contentDescription = "Album artwork unavailable"
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val outer = dp(context, (sizeDp * 0.66f).toInt())
        val inner = dp(context, (sizeDp * 0.2f).toInt())
        addView(View(context).apply { background = rounded(ART_FALLBACK_FG, outer / 2f) }, FrameLayout.LayoutParams(outer, outer, Gravity.CENTER))
        addView(View(context).apply { background = rounded(ART_FALLBACK_BG, inner / 2f) }, FrameLayout.LayoutParams(inner, inner, Gravity.CENTER))
        background = rounded(ART_FALLBACK_BG, dp(context, 8).toFloat())
    }

    fun card(context: Context, color: Int = CONTENT, radiusDp: Float = 10f): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
        background = rounded(color, dp(context, radiusDp).toFloat())
    }

    fun action(context: Context, title: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        label(context, title, 14f, if (primary) ON_ACCENT else PRIMARY_TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(context, 48)
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
            background = rounded(if (primary) ACCENT else CONTROL, dp(context, 8).toFloat())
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

    fun bytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format(Locale.ROOT, "%.0f MB", bytes / (1024.0 * 1024))
        bytes >= 1024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
