package com.arwen.core.tts

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class AudioMasteringProcessorTest {

    @Test
    fun `normalizes quiet speech RMS and caps peaks below clipping`() {
        val sampleRate = 24_000
        val quietSine = FloatArray(sampleRate) { i ->
            0.07f * sin(2.0 * Math.PI * 300.0 * i / sampleRate).toFloat()
        }
        // Inject a loud transient spike
        quietSine[sampleRate / 2] = 0.99f

        val processed = AudioMasteringProcessor.process(quietSine, sampleRate)
        assertThat(processed.size).isEqualTo(quietSine.size)

        val maxPeak = processed.maxOf { abs(it) }
        assertThat(maxPeak).isAtMost(0.95f)
        // Quiet signal peak over one full 300Hz period should be boosted toward target RMS
        val periodPeak = processed.slice(sampleRate / 4 until sampleRate / 4 + 100).maxOf { abs(it) }
        assertThat(periodPeak).isGreaterThan(0.10f)
        // Fade-in starts at 0
        assertThat(abs(processed[0])).isLessThan(0.001f)
    }

    @Test
    fun `generates bounded low-level comfort noise`() {
        var state = 12345L
        repeat(200) {
            val (next, sample) = AudioMasteringProcessor.nextComfortNoiseSample(state)
            state = next
            assertThat(abs(sample.toInt())).isAtMost(16)
        }
    }
}
