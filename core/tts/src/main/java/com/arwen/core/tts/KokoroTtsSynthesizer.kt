package com.arwen.core.tts

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

data class SynthesizedChunkResult(
    val wavFile: File,
    val sampleRate: Int,
    val durationMs: Long,
)

/**
 * Motore vocale offline dedicato esclusivamente a Kokoro Multi-Lang INT8 su Sherpa-ONNX.
 * Opera su un thread pool isolato per mantenere reattiva la UI e serializzare l'accesso al grafo ONNX.
 */
@Singleton
class KokoroTtsSynthesizer @Inject constructor(
    private val assetManager: BundledKokoroAssetManager,
) {
    private val ttsExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "arwen-kokoro-tts").apply {
            priority = Thread.NORM_PRIORITY + 1
        }
    }
    private val ttsDispatcher: CoroutineDispatcher = ttsExecutor.asCoroutineDispatcher()

    @Volatile
    private var offlineTts: OfflineTts? = null

    suspend fun warmup() = withContext(ttsDispatcher) {
        ensureEngineInitialized()
    }

    suspend fun synthesizeToWav(
        text: String,
        voice: ItalianVoice,
        speechRate: Float,
        trailingSilenceMs: Long,
        outputFile: File,
    ): SynthesizedChunkResult = withContext(ttsDispatcher) {
        val engine = ensureEngineInitialized()
        val clampedSpeed = speechRate.coerceIn(0.75f, 2.0f)
        val audio = engine.generate(
            text = text,
            sid = voice.speakerId,
            speed = clampedSpeed,
        )

        val sampleRate = audio.sampleRate.takeIf { it > 0 } ?: DEFAULT_SAMPLE_RATE_HZ
        WavEncoder.writePcm16Wav(
            samples = audio.samples,
            sampleRate = sampleRate,
            trailingSilenceMs = trailingSilenceMs,
            outputFile = outputFile,
        )

        val totalSamples = audio.samples.size + ((sampleRate * trailingSilenceMs) / 1000L)
        val durationMs = ((totalSamples * 1000L) / sampleRate).coerceAtLeast(1L)
        SynthesizedChunkResult(
            wavFile = outputFile,
            sampleRate = sampleRate,
            durationMs = durationMs,
        )
    }

    private fun ensureEngineInitialized(): OfflineTts {
        offlineTts?.let { return it }

        val paths = kotlinx.coroutines.runBlocking { assetManager.ensurePrepared() }
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)

        val kokoroConfig = OfflineTtsKokoroModelConfig(
            model = paths.modelFile.absolutePath,
            voices = paths.voicesFile.absolutePath,
            tokens = paths.tokensFile.absolutePath,
            dataDir = paths.espeakDataDir.absolutePath,
            lexicon = "",
            lang = "it",
            lengthScale = 1.0f,
        )

        val modelConfig = OfflineTtsModelConfig(
            kokoro = kokoroConfig,
            numThreads = threads,
            debug = false,
            provider = "cpu",
        )

        val ttsConfig = OfflineTtsConfig(
            model = modelConfig,
            maxNumSentences = 1,
            silenceScale = 0.25f,
        )

        return OfflineTts(assetManager = null, config = ttsConfig).also {
            offlineTts = it
        }
    }

    fun release() {
        ttsExecutor.execute {
            offlineTts?.free()
            offlineTts = null
        }
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE_HZ = 24_000
    }
}
