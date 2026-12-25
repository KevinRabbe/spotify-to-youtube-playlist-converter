package com.kevin.personalmusic

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** The approved record shown on Now Playing when a track has no cover art. */
internal class RecordDrawable(private val cornerRadius: Float) : Drawable() {
    private val sleeve = Paint(Paint.ANTI_ALIAS_FLAG)
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF20272F.toInt() }
    private val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C3843.toInt(); style = Paint.Style.STROKE }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF86B7AA.toInt() }
    private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF142027.toInt() }

    override fun onBoundsChange(bounds: Rect) {
        sleeve.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(),
            0xFF35464B.toInt(), 0xFF1E2932.toInt(), Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val size = minOf(bounds.width(), bounds.height()).toFloat()
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        canvas.drawRoundRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), cornerRadius, cornerRadius, sleeve)
        val radius = size * 0.39f
        canvas.drawCircle(x, y, radius, disc)
        groove.strokeWidth = size * 0.005f
        for (ring in 1..9) canvas.drawCircle(x, y, radius * (0.36f + ring * 0.066f), groove)
        canvas.drawCircle(x, y, size * 0.125f, label)
        canvas.drawCircle(x, y, size * 0.012f, hole)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
