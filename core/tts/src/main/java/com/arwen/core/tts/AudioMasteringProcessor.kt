package com.arwen.core.tts

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pipeline di mastering trasparente per audiolibri a 24 kHz:
 * - Filtro DC-block (~35 Hz) per rimuovere ronzii sub-sonici preservando brillantezza e timbro.
 * - Normalizzazione delicata per preservare il contrasto espressivo/drammatico della voce Kokoro.
 * - Soft-knee limiter sopra 0.82 per prevenire clipping.
 * - Micro fade-in (3 ms) e fade-out (5 ms) + comfort noise ultra-lieve nelle pause.
 */
object AudioMasteringProcessor {

    private const val TARGET_ACTIVE_RMS = 0.13f
    private const val ACTIVE_GATE_THRESHOLD = 0.005f
    private const val MIN_GAIN = 0.75f
    private const val MAX_GAIN = 1.45f
    private const val LIMITER_KNEE = 0.82f
    private const val COMFORT_NOISE_PEAK = 0.00018f // ~ -75 dBFS

    fun process(samples: FloatArray, sampleRate: Int): FloatArray {
        if (samples.isEmpty()) return samples

        val filtered = FloatArray(samples.size)

        // 1. Solo DC-block high-pass (~35 Hz), nessuna attenuazione delle armoniche vocali
        val rDc = exp(-2.0 * Math.PI * 35.0 / sampleRate.toDouble()).toFloat()
        var prevIn = 0f
        var prevHp = 0f

        for (i in samples.indices) {
            val x = samples[i]
            val hp = x - prevIn + rDc * prevHp
            prevIn = x
            prevHp = hp
            filtered[i] = hp
        }

        // 2. Calcolo RMS sulle sole porzioni vocali attive con range dinamico rispettato
        var sumSq = 0.0
        var activeCount = 0
        for (s in filtered) {
            if (abs(s) > ACTIVE_GATE_THRESHOLD) {
                sumSq += (s * s).toDouble()
                activeCount++
            }
        }

        val gain = if (activeCount > 0) {
            val rms = sqrt(sumSq / activeCount.toDouble()).toFloat()
            if (rms > 1e-5f) (TARGET_ACTIVE_RMS / rms).coerceIn(MIN_GAIN, MAX_GAIN) else 1.0f
        } else {
            1.0f
        }

        // 3. Guadagno moderato + Soft-knee limiter trasparente
        for (i in filtered.indices) {
            filtered[i] = softLimit(filtered[i] * gain)
        }

        // 4. Micro fade-in (3 ms) e fade-out (5 ms)
        val fadeInSamples = minOf((sampleRate * 3) / 1000, filtered.size / 4)
        for (i in 0 until fadeInSamples) {
            filtered[i] *= i.toFloat() / fadeInSamples.toFloat()
        }

        val fadeOutSamples = minOf((sampleRate * 5) / 1000, filtered.size / 4)
        val fadeOutStart = filtered.size - fadeOutSamples
        for (i in 0 until fadeOutSamples) {
            val factor = (fadeOutSamples - i).toFloat() / fadeOutSamples.toFloat()
            filtered[fadeOutStart + i] *= factor
        }

        return filtered
    }

    fun nextComfortNoiseSample(state: Long): Pair<Long, Short> {
        val next = (state * 6364136223846793005L + 1442695040888963407L)
        val unit = ((next ushr 33).toInt().toFloat() / Int.MAX_VALUE.toFloat()) * 2f - 1f
        val sample = (unit * COMFORT_NOISE_PEAK * 32767f).toInt().coerceIn(-10, 10).toShort()
        return next to sample
    }

    /**
     * Rimuove il silenzio morto iniziale/finale generato dal modello neurale
     * mantenendo un margine naturale di [marginMs] millisecondi per evitare tagli netti.
     */
    fun trimOuterSilence(
        samples: FloatArray,
        sampleRate: Int,
        marginMs: Int = 20,
        threshold: Float = 0.004f,
    ): FloatArray {
        if (samples.isEmpty() || sampleRate <= 0) return samples
        var firstActive = 0
        while (firstActive < samples.size && abs(samples[firstActive]) <= threshold) {
            firstActive++
        }
        if (firstActive >= samples.size) return samples

        var lastActive = samples.lastIndex
        while (lastActive > firstActive && abs(samples[lastActive]) <= threshold) {
            lastActive--
        }

        val marginSamples = (sampleRate * marginMs) / 1000
        val start = (firstActive - marginSamples).coerceAtLeast(0)
        val end = (lastActive + 1 + marginSamples).coerceAtMost(samples.size)
        if (start == 0 && end == samples.size) return samples
        return samples.copyOfRange(start, end)
    }

    private fun softLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= LIMITER_KNEE) return x
        val sign = if (x >= 0f) 1f else -1f
        val headroom = 0.95f - LIMITER_KNEE
        val excess = (ax - LIMITER_KNEE) / headroom
        return sign * (LIMITER_KNEE + headroom * tanh(excess.toDouble()).toFloat())
    }
}
