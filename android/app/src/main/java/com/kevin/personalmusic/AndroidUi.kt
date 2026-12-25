package com.kevin.personalmusic

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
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
        setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 4))
    }

    fun sectionHeader(context: Context, title: String, subtitle: String = "", trailing: List<View> = emptyList()): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(context, 16), 0, dp(context, 8))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(context, title, 18f, bold = true))
            if (subtitle.isNotBlank()) addView(label(context, subtitle, 13f, SECONDARY_TEXT))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        trailing.forEach(::addView)
    }

    fun trackIdentity(context: Context, title: String, meta: String, current: Boolean = false): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        addView(label(context, title.ifBlank { "Untitled track" }, 14f, if (current) ACCENT else PRIMARY_TEXT, bold = true))
        addView(label(context, meta.ifBlank { "Unknown artist" }, 12f, SECONDARY_TEXT))
    }

    /** Artist and length on one line, so long titles keep the row's width. */
    fun trackMeta(artist: String, durationSeconds: Long): String =
        listOfNotNull(artist.ifBlank { "Unknown artist" }, duration(durationSeconds).takeIf { durationSeconds > 0 }).joinToString(" · ")

    fun icon(context: Context, resource: Int, tint: Int = PRIMARY_TEXT): Drawable =
        checkNotNull(context.getDrawable(resource)).mutate().apply { setTint(tint) }

    /** The square symbol shown in front of tracks and collections. */
    fun iconTile(context: Context, resource: Int, background: Int = ART_FALLBACK_BG, tint: Int = ART_FALLBACK_FG, sizeDp: Int = 40): View = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        this.background = rounded(background, dp(context, 6).toFloat())
        foreground = icon(context, resource, tint)
        foregroundGravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp)).apply { rightMargin = dp(context, 12) }
    }

    fun artworkFallback(context: Context, current: Boolean = false): View =
        if (current) iconTile(context, R.drawable.ic_music, COLLECTION_TEAL_BG, COLLECTION_TEAL_FG) else iconTile(context, R.drawable.ic_music)

    /** An icon-only button. It stays a TextView so callers can treat every action alike. */
    fun iconAction(context: Context, resource: Int, description: String, tint: Int = SECONDARY_TEXT, onClick: () -> Unit): TextView = TextView(context).apply {
        minWidth = dp(context, 48)
        minHeight = dp(context, 48)
        contentDescription = description
        isClickable = true
        isFocusable = true
        background = RippleDrawable(ColorStateList.valueOf(ACTIVE), null, rounded(CONTENT, dp(context, 24).toFloat()))
        setIcon(this, resource, tint)
        setOnClickListener { onClick() }
    }

    fun setIcon(view: TextView, resource: Int, tint: Int) {
        view.foreground = icon(view.context, resource, tint)
        view.foregroundGravity = Gravity.CENTER
    }

    /** Puts an icon in front of a text button's label. */
    fun withIcon(view: TextView, resource: Int): TextView = view.apply {
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon(context, resource, currentTextColor), null, null, null)
        compoundDrawablePadding = dp(context, 8)
    }

    /** Flat list row with a quiet line below it, as in the approved track lists. */
    fun rowBackground(context: Context, color: Int = Color.TRANSPARENT): Drawable =
        LayerDrawable(arrayOf(rounded(color, dp(context, 8).toFloat()), ColorDrawable(BORDER))).apply {
            setLayerHeight(1, maxOf(1, dp(context, 1) / 2))
            setLayerGravity(1, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
        }

    fun tab(context: Context, title: String, selected: Boolean, onClick: () -> Unit): TextView =
        label(context, title, 14f, if (selected) ACCENT else SECONDARY_TEXT, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(context, 48)
            isClickable = true
            isFocusable = true
            isSelected = selected
            contentDescription = title
            background = LayerDrawable(arrayOf(ColorDrawable(if (selected) ACCENT else BORDER))).apply {
                setLayerHeight(0, dp(context, if (selected) 2 else 1))
                setLayerGravity(0, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
            }
            setOnClickListener { onClick() }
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
