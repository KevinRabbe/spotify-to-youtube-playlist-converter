package com.kevin.personalmusic

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Five configurable peaking filters applied to decoded PCM before Android's output path. */
@UnstableApi
internal class EqualizerAudioProcessor(initialSettings: EqualizerSettings) : AudioProcessor {
    @Volatile
    var settings: EqualizerSettings = sanitize(initialSettings)
        set(value) { field = sanitize(value) }

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var configuredSettings: EqualizerSettings? = null
    private var filters: List<FilterCoefficients> = emptyList()
    private var states: Array<Array<FilterState>> = emptyArray()
    private var outputBuffer = EMPTY_BUFFER
    private var reusableOutputBuffer = EMPTY_BUFFER
    private var inputEnded = false

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        configureFilters(force = true)
        return if (isPcmEncoding()) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun isActive(): Boolean = sampleRate > 0 && channelCount > 0 && isPcmEncoding()

    override fun queueInput(inputBuffer: ByteBuffer) {
        check(!outputBuffer.hasRemaining()) { "Media3 must drain equalized PCM before queuing more" }
        if (!isActive()) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        configureFilters(force = false)
        val source = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) Float.SIZE_BYTES else Short.SIZE_BYTES
        val sampleCount = source.remaining() / bytesPerSample
        if (sampleCount == 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val requiredBytes = source.remaining()
        val output = if (reusableOutputBuffer.capacity() >= requiredBytes) {
            reusableOutputBuffer.clear()
            reusableOutputBuffer.order(ByteOrder.nativeOrder())
            reusableOutputBuffer
        } else {
            ByteBuffer.allocateDirect(requiredBytes).order(ByteOrder.nativeOrder())
        }
        reusableOutputBuffer = EMPTY_BUFFER
        repeat(sampleCount) { index ->
            val channel = index % channelCount
            val input = if (encoding == C.ENCODING_PCM_FLOAT) source.getFloat().toDouble()
            else source.getShort().toDouble() / Short.MAX_VALUE
            var sample = input
            if (settings.enabled) {
                filters.forEachIndexed { filterIndex, coefficients ->
                    sample = states[channel][filterIndex].process(sample, coefficients)
                }
            }
            if (encoding == C.ENCODING_PCM_FLOAT) {
                output.putFloat(sample.coerceIn(-1.0, 1.0).toFloat())
            } else {
                output.putShort((sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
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

    override fun queueEndOfStream() { inputEnded = true }
    override fun isEnded(): Boolean = inputEnded && !outputBuffer.hasRemaining()

    @Suppress("OVERRIDE_DEPRECATION")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        reusableOutputBuffer = EMPTY_BUFFER
        inputEnded = false
        resetFilterState()
    }

    override fun reset() {
        flush()
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
        configuredSettings = null
        filters = emptyList()
        states = emptyArray()
    }

    private fun configureFilters(force: Boolean) {
        val selected = settings
        if (!force && configuredSettings == selected) return
        configuredSettings = selected
        filters = if (selected.enabled && sampleRate > 0) {
            EqualizerPolicy.targetFrequenciesHz.mapIndexedNotNull { index, centerHz ->
                val level = selected.levelsMillibels[index]
                if (level == 0 || centerHz >= sampleRate / 2.0) null
                else FilterCoefficients.peaking(sampleRate, centerHz.toDouble(), level / 100.0)
            }
        } else emptyList()
        states = Array(channelCount.coerceAtLeast(0)) { Array(filters.size) { FilterState() } }
    }

    private fun resetFilterState() {
        states.forEach { channel -> channel.forEach(FilterState::reset) }
    }

    private fun isPcmEncoding(): Boolean = encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT

    private fun sanitize(value: EqualizerSettings) = value.copy(levelsMillibels = EqualizerPolicy.sanitize(value.levelsMillibels))

    private data class FilterCoefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        companion object {
            fun peaking(sampleRate: Int, centerHz: Double, gainDb: Double, q: Double = 1.0): FilterCoefficients {
                val omega = 2.0 * PI * centerHz / sampleRate
                val sine = sin(omega)
                val cosine = cos(omega)
                val amplitude = 10.0.pow(gainDb / 40.0)
                val alpha = sine / (2.0 * q)
                val a0 = 1.0 + alpha / amplitude
                return FilterCoefficients(
                    b0 = (1.0 + alpha * amplitude) / a0,
                    b1 = (-2.0 * cosine) / a0,
                    b2 = (1.0 - alpha * amplitude) / a0,
                    a1 = (-2.0 * cosine) / a0,
                    a2 = (1.0 - alpha / amplitude) / a0,
                )
            }
        }
    }

    private class FilterState {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(input: Double, coefficients: FilterCoefficients): Double {
            val output = coefficients.b0 * input + z1
            z1 = coefficients.b1 * input - coefficients.a1 * output + z2
            z2 = coefficients.b2 * input - coefficients.a2 * output
            return output
        }

        fun reset() { z1 = 0.0; z2 = 0.0 }
    }

    private companion object {
        val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}
