package com.arwen.core.tts

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pipeline di mastering audio offline stile audiolibro per campioni PCM float a 24 kHz:
 * 1. Filtro DC-block (~55 Hz) per rimuovere ronzii sub-sonici.
 * 2. De-esser / roll-off dolce sulle alte frequenze per attenuare sibilanti aspre.
 * 3. Normalizzazione RMS della sola voce attiva verso -16 dBFS.
 * 4. Soft-knee limiter per prevenire clipping mantenendo dinamica naturale.
 * 5. Micro fade-in (3 ms) e fade-out (5 ms) per transizioni senza click.
 */
object AudioMasteringProcessor {

    private const val TARGET_ACTIVE_RMS = 0.16f // ~ -15.9 dBFS
    private const val ACTIVE_GATE_THRESHOLD = 0.005f
    private const val MIN_GAIN = 0.55f
    private const val MAX_GAIN = 2.6f
    private const val LIMITER_KNEE = 0.72f
    private const val COMFORT_NOISE_PEAK = 0.00035f // ~ -69 dBFS

    fun process(samples: FloatArray, sampleRate: Int): FloatArray {
        if (samples.isEmpty()) return samples

        val filtered = FloatArray(samples.size)

        // 1. High-pass DC block (~55 Hz) + dolce smoothing sibilanti
        val rDc = exp(-2.0 * Math.PI * 55.0 / sampleRate.toDouble()).toFloat()
        var prevIn = 0f
        var prevHp = 0f
        var prevLp = 0f

        for (i in samples.indices) {
            val x = samples[i]
            val hp = x - prevIn + rDc * prevHp
            prevIn = x
            prevHp = hp

            // Roll-off molto leggero sulle altissime frequenze (85% diretto + 15% campione precedente)
            val smooth = 0.85f * hp + 0.15f * prevLp
            prevLp = hp
            filtered[i] = smooth
        }

        // 2. Calcolo RMS sulle sole porzioni vocali attive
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

        // 3. Guadagno + Soft-knee limiter
        for (i in filtered.indices) {
            val boosted = filtered[i] * gain
            filtered[i] = softLimit(boosted)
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

    /**
     * Genera un comfort noise bassissimo (-69 dBFS) al posto del silenzio digitale assoluto
     * per evitare l'effetto di "stacco nel vuoto" tra frasi in cuffia.
     */
    fun nextComfortNoiseSample(state: Long): Pair<Long, Short> {
        val next = (state * 6364136223846793005L + 1442695040888963407L)
        val unit = ((next ushr 33).toInt().toFloat() / Int.MAX_VALUE.toFloat()) * 2f - 1f
        val sample = (unit * COMFORT_NOISE_PEAK * 32767f).toInt().coerceIn(-16, 16).toShort()
        return next to sample
    }

    private fun softLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= LIMITER_KNEE) return x
        val sign = if (x >= 0f) 1f else -1f
        val headroom = 0.94f - LIMITER_KNEE
        val excess = (ax - LIMITER_KNEE) / headroom
        return sign * (LIMITER_KNEE + headroom * tanh(excess.toDouble()).toFloat())
    }
}
