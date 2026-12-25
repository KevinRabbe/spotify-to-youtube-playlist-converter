package com.kevin.personalmusic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.View
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal object ArtworkScaling {
    /** Largest power-of-two reduction that still covers a square of [target] pixels. */
    fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (minOf(width, height) / (sample * 2) >= target.coerceAtLeast(1)) sample *= 2
        return sample
    }

    fun decode(file: File, targetPx: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) return null
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inSampleSize = sampleSize(size.outWidth, size.outHeight, targetPx)
        })
    }
}

/** A cover cropped to fill its bounds, with the same rounded corners as the fallback symbol. */
internal class CoverDrawable(private val bitmap: Bitmap, private val cornerRadius: Float) : Drawable() {
    private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also { it.shader = shader }
    private val area = RectF()

    override fun onBoundsChange(bounds: Rect) {
        area.set(bounds)
        val scale = maxOf(area.width() / bitmap.width, area.height() / bitmap.height)
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(area.centerX() - bitmap.width * scale / 2f, area.centerY() - bitmap.height * scale / 2f)
        })
    }

    override fun draw(canvas: Canvas) = canvas.drawRoundRect(area, cornerRadius, cornerRadius, paint)
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Replaces a view's fallback symbol with the track's cover once it is available. Call from the main thread. */
internal class ArtworkLoader(private val scope: CoroutineScope, private val findFile: (trackId: String) -> File?) {
    private val covers = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val withoutCover = mutableSetOf<String>()
    private val worker = Dispatchers.IO.limitedParallelism(3)
    private var generation = 0

    /** Forgets everything, for a new library or account. */
    fun reset() {
        generation++
        covers.evictAll()
        withoutCover.clear()
    }

    fun show(view: View, trackId: String, sizePx: Int, cornerRadius: Float) {
        if (trackId.isBlank() || trackId in withoutCover) return
        val key = "$trackId/$sizePx"
        covers.get(key)?.let { return apply(view, it, cornerRadius) }
        val requested = generation
        scope.launch {
            val cover = try {
                withContext(worker) { findFile(trackId)?.let { ArtworkScaling.decode(it, sizePx) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (requested != generation) return@launch
            if (cover == null) withoutCover += trackId else {
                covers.put(key, cover)
                apply(view, cover, cornerRadius)
            }
        }
    }

    private fun apply(view: View, cover: Bitmap, cornerRadius: Float) {
        view.foreground = null
        view.background = CoverDrawable(cover, cornerRadius)
    }
}
