package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin DSP audio mastering math utilities with zero external dependencies.
 */
object DSPMath {

    /**
     * Applies a 2nd-order Butterworth IIR high-pass filter to remove sub-vocal rumble (e.g. < 80 Hz).
     */
    fun applyHighPass(samples: FloatArray, sampleRate: Int, cutoff: Float): FloatArray {
        if (samples.isEmpty() || sampleRate <= 0 || cutoff <= 0f || cutoff >= sampleRate * 0.45f) {
            return samples.copyOf()
        }

        val omega = 2.0 * PI * cutoff / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val q = 0.7071067811865476 // Butterworth Q = 1 / sqrt(2)
        val alpha = sn / (2.0 * q)

        val b0 = (1.0 + cs) / 2.0
        val b1 = -(1.0 + cs)
        val b2 = (1.0 + cs) / 2.0
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cs
        val a2 = 1.0 - alpha

        val nb0 = (b0 / a0).toFloat()
        val nb1 = (b1 / a0).toFloat()
        val nb2 = (b2 / a0).toFloat()
        val na1 = (a1 / a0).toFloat()
        val na2 = (a2 / a0).toFloat()

        val output = FloatArray(samples.size)
        var x1 = 0f
        var x2 = 0f
        var y1 = 0f
        var y2 = 0f

        for (i in samples.indices) {
            val x0 = if (samples[i].isFinite()) samples[i] else 0f
            val y0 = nb0 * x0 + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
            output[i] = y0
        }
        return output
    }

    /**
     * Applies a soft-knee dynamic range compressor with smooth envelope tracking to even out vocal loudness.
     */
    fun applyCompressor(samples: FloatArray, thresholdDb: Float, ratio: Float): FloatArray {
        if (samples.isEmpty() || ratio <= 1.0f) {
            return samples.copyOf()
        }

        val kneeWidthDb = 6.0
        val halfKneeDb = kneeWidthDb / 2.0
        // Envelope coefficients tuned for 16 kHz speech (~5 ms attack, ~85 ms release)
        val attackCoeff = exp(-1.0 / (0.005 * 16000.0))
        val releaseCoeff = exp(-1.0 / (0.085 * 16000.0))

        // Gentle automatic makeup gain based on compression ratio & threshold
        val makeupDb = max(0.0, (-thresholdDb.toDouble()) * (1.0 - 1.0 / ratio) * 0.25)

        val output = FloatArray(samples.size)
        var env = 0.0

        for (i in samples.indices) {
            val raw = if (samples[i].isFinite()) samples[i] else 0f
            val level = abs(raw.toDouble())

            env = if (level > env) {
                attackCoeff * env + (1.0 - attackCoeff) * level
            } else {
                releaseCoeff * env + (1.0 - releaseCoeff) * level
            }

            val envDb = 20.0 * log10(max(env, 1e-7))
            val overThreshold = envDb - thresholdDb

            val compressedDb = when {
                2.0 * overThreshold < -kneeWidthDb -> envDb
                2.0 * abs(overThreshold) <= kneeWidthDb -> {
                    val delta = overThreshold + halfKneeDb
                    envDb + (1.0 / ratio - 1.0) * (delta * delta) / (2.0 * kneeWidthDb)
                }
                else -> thresholdDb + overThreshold / ratio
            }

            val gainDb = (compressedDb - envDb) + makeupDb
            val linearGain = 10.0.pow(gainDb / 20.0).toFloat()
            output[i] = (raw * linearGain).coerceIn(-1.5f, 1.5f)
        }

        return output
    }

    /**
     * Applies a peaking EQ IIR biquad filter (e.g. 3000 Hz, +3 dB, Q = 1.0 for crisp vocal presence).
     */
    fun applyPeakingEQ(
        samples: FloatArray,
        sampleRate: Int,
        freq: Float,
        gainDb: Float,
        q: Float
    ): FloatArray {
        if (samples.isEmpty() || sampleRate <= 0 || freq <= 0f || freq >= sampleRate * 0.45f || abs(gainDb) < 0.01f) {
            return samples.copyOf()
        }

        val a = 10.0.pow(gainDb.toDouble() / 40.0)
        val omega = 2.0 * PI * freq / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val safeQ = max(q.toDouble(), 0.1)
        val alpha = sn / (2.0 * safeQ)

        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cs
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cs
        val a2 = 1.0 - alpha / a

        val nb0 = (b0 / a0).toFloat()
        val nb1 = (b1 / a0).toFloat()
        val nb2 = (b2 / a0).toFloat()
        val na1 = (a1 / a0).toFloat()
        val na2 = (a2 / a0).toFloat()

        val output = FloatArray(samples.size)
        var x1 = 0f
        var x2 = 0f
        var y1 = 0f
        var y2 = 0f

        for (i in samples.indices) {
            val x0 = if (samples[i].isFinite()) samples[i] else 0f
            val y0 = nb0 * x0 + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
            output[i] = y0
        }
        return output
    }

    /**
     * Scales the entire array uniformly so its absolute peak reaches [targetPeak] (e.g. 0.891f for -1.0 dBFS).
     */
    fun normalizeAudio(samples: FloatArray, targetPeak: Float): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        var maxPeak = 0f
        for (s in samples) {
            if (s.isFinite()) {
                val a = abs(s)
                if (a > maxPeak) maxPeak = a
            }
        }
        if (maxPeak < 1e-6f) {
            return FloatArray(samples.size)
        }

        val safeTarget = min(abs(targetPeak), 1.0f)
        val scale = safeTarget / maxPeak
        val output = FloatArray(samples.size)
        for (i in samples.indices) {
            val v = if (samples[i].isFinite()) samples[i] * scale else 0f
            output[i] = v.coerceIn(-1.0f, 1.0f)
        }
        return output
    }

    fun calculateRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) {
            if (s.isFinite()) {
                sum += (s * s).toDouble()
            }
        }
        return sqrt(sum / samples.size).toFloat()
    }
}
