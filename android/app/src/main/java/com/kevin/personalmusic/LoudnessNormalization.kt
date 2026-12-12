package com.kevin.personalmusic

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/** A bounded, smoothed per-track RMS target. It never writes beyond full-scale PCM. */
internal class LoudnessNormalizationPolicy {
    private var smoothedMeanSquare = 0.0
    private var hasEstimate = false
    private var currentGain = 1.0

    @Synchronized
    fun gainForBlock(blockRms: Double, durationSeconds: Double, enabled: Boolean): Float {
        if (!enabled) {
            resetLocked()
            return 1f
        }
        if (blockRms.isFinite() && blockRms > MIN_ANALYZED_RMS && durationSeconds.isFinite() && durationSeconds > 0) {
            val blockMeanSquare = blockRms * blockRms
            val analysisAlpha = exp(-durationSeconds / ANALYSIS_WINDOW_SECONDS)
            smoothedMeanSquare = if (hasEstimate) {
                analysisAlpha * smoothedMeanSquare + (1.0 - analysisAlpha) * blockMeanSquare
            } else {
                blockMeanSquare
            }
            hasEstimate = true

            val estimate = sqrt(smoothedMeanSquare).coerceAtLeast(MIN_ANALYZED_RMS)
            val desiredGain = (TARGET_RMS / estimate).coerceIn(MIN_GAIN, MAX_GAIN)
            val responseSeconds = if (desiredGain < currentGain) ATTACK_SECONDS else RELEASE_SECONDS
            val responseAlpha = exp(-durationSeconds / responseSeconds)
            currentGain = desiredGain + (currentGain - desiredGain) * responseAlpha
        }
        return currentGain.toFloat().coerceIn(MIN_GAIN.toFloat(), MAX_GAIN.toFloat())
    }

    @Synchronized
    fun reset() = resetLocked()

    private fun resetLocked() {
        smoothedMeanSquare = 0.0
        hasEstimate = false
        currentGain = 1.0
    }

    companion object {
        const val TARGET_RMS = 0.12589254 // approximately -18 dBFS
        const val MIN_GAIN = 0.25
        const val MAX_GAIN = 4.0
        private const val MIN_ANALYZED_RMS = 0.001
        private const val ANALYSIS_WINDOW_SECONDS = 0.65
        private const val ATTACK_SECONDS = 0.08
        private const val RELEASE_SECONDS = 0.25
    }
}

/** In-stream RMS normalization for decoded 16-bit or float PCM. */
@UnstableApi
internal class LoudnessNormalizationAudioProcessor(enabled: Boolean) : AudioProcessor {
    private val policy = LoudnessNormalizationPolicy()
    @Volatile var enabled = enabled
        set(value) {
            field = value
            if (!value) policy.reset()
        }
    @Volatile var currentGain = 1f
        private set

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var outputBuffer = EMPTY_BUFFER
    private var reusableOutputBuffer = EMPTY_BUFFER
    private var inputEnded = false

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        return if (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun isActive(): Boolean = sampleRate > 0 && channelCount > 0 &&
        (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT)

    override fun queueInput(inputBuffer: ByteBuffer) {
        check(!outputBuffer.hasRemaining()) { "Media3 must drain normalized PCM before queuing more" }
        val source = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) Float.SIZE_BYTES else Short.SIZE_BYTES
        val sampleCount = source.remaining() / bytesPerSample
        if (sampleCount == 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        var sumSquares = 0.0
        if (encoding == C.ENCODING_PCM_FLOAT) {
            for (index in 0 until sampleCount) {
                val value = source.getFloat(source.position() + index * Float.SIZE_BYTES).toDouble()
                sumSquares += value * value
            }
        } else {
            for (index in 0 until sampleCount) {
                val value = source.getShort(source.position() + index * Short.SIZE_BYTES).toDouble() / Short.MAX_VALUE
                sumSquares += value * value
            }
        }
        val blockRms = sqrt(sumSquares / sampleCount)
        val frames = sampleCount / channelCount
        val gain = policy.gainForBlock(blockRms, frames.toDouble() / sampleRate, enabled)
        currentGain = gain

        val requiredBytes = source.remaining()
        val output = if (reusableOutputBuffer.capacity() >= requiredBytes) {
            reusableOutputBuffer.clear()
            reusableOutputBuffer.order(ByteOrder.nativeOrder())
            reusableOutputBuffer
        } else {
            ByteBuffer.allocateDirect(requiredBytes).order(ByteOrder.nativeOrder())
        }
        reusableOutputBuffer = EMPTY_BUFFER
        if (encoding == C.ENCODING_PCM_FLOAT) {
            repeat(sampleCount) {
                output.putFloat((source.getFloat() * gain).coerceIn(-1f, 1f))
            }
        } else {
            repeat(sampleCount) {
                val scaled = (source.getShort() * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                output.putShort(scaled.toShort())
            }
        }
        output.flip()
        outputBuffer = output
        inputBuffer.position(inputBuffer.limit())
    }

    override fun getOutput(): ByteBuffer {
        val output = outputBuffer
        outputBuffer = EMPTY_BUFFER
        if (output.capacity() > 0) reusableOutputBuffer = output
        return output
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun isEnded(): Boolean = inputEnded && !outputBuffer.hasRemaining()

    @Suppress("OVERRIDE_DEPRECATION")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        reusableOutputBuffer = EMPTY_BUFFER
        inputEnded = false
        resetTrack()
    }

    override fun reset() {
        flush()
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
    }

    fun resetTrack() {
        policy.reset()
        currentGain = 1f
    }

    private companion object {
        val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}

internal object LoudnessNormalizationSettingsStore {
    const val ENABLED_KEY = "normalize_track_loudness"

    fun read(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(AudioSettingsStore.PREFERENCES, Context.MODE_PRIVATE)
        .getBoolean(ENABLED_KEY, false)

    fun write(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(AudioSettingsStore.PREFERENCES, Context.MODE_PRIVATE).edit()
            .putBoolean(ENABLED_KEY, enabled)
            .apply()
    }
}
