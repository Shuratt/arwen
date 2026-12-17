package com.arwen.core.tts

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.io.File
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class SynthesizedChunkResult(
    val wavFile: File,
    val sampleRate: Int,
    val durationMs: Long,
)

data class SynthesizedPcmResult(
    val pcm16: ShortArray,
    val sampleRate: Int,
    val durationMs: Long,
)

/**
 * Motore vocale offline dedicato a Kokoro Multi-Lang su Sherpa-ONNX.
 * Utilizza una coda con priorità e cancellazione immediata tramite `generateWithCallback`
 * così il Tap-to-Read dell'utente interrompe subito eventuale pre-fetch in corso.
 */
@Singleton
class KokoroTtsSynthesizer @Inject constructor(
    private val assetManager: BundledKokoroAssetManager,
) {
    private data class QueuedTask(
        val priority: Int, // 0 = Alta (utente), 1 = Bassa (prefetch/offline)
        val seq: Long,
        val block: () -> Unit,
    ) : Comparable<QueuedTask> {
        override fun compareTo(other: QueuedTask): Int {
            val p = priority.compareTo(other.priority)
            return if (p != 0) p else seq.compareTo(other.seq)
        }
    }

    private val queue = PriorityBlockingQueue<QueuedTask>()
    private val sequenceGen = AtomicLong(0L)
    private val urgentEpoch = AtomicLong(0L)

    @Volatile
    private var offlineTts: OfflineTts? = null

    private val workerThread = Thread({
        while (!Thread.currentThread().isInterrupted) {
            try {
                val task = queue.take()
                task.block()
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                // Evita la morte del thread worker su eccezioni isolate di singolo task
            }
        }
    }, "arwen-kokoro-tts").apply {
        isDaemon = true
        priority = Thread.NORM_PRIORITY + 1
        start()
    }

    suspend fun warmup() {
        val deferred = CompletableDeferred<Unit>()
        queue.offer(
            QueuedTask(priority = PRIORITY_LOW, seq = sequenceGen.incrementAndGet()) {
                runCatching { ensureEngineInitialized() }
                    .fold(
                        onSuccess = { deferred.complete(Unit) },
                        onFailure = { deferred.completeExceptionally(it) },
                    )
            },
        )
        deferred.await()
    }

    /**
     * Segnala l'annullamento di qualsiasi pre-fetch in esecuzione su C++ Sherpa-ONNX.
     */
    fun preemptLowPriorityTasks() {
        urgentEpoch.incrementAndGet()
    }

    suspend fun synthesizeToWav(
        text: String,
        voice: ItalianVoice,
        speechRate: Float,
        trailingSilenceMs: Long,
        outputFile: File,
        highPriority: Boolean = false,
    ): SynthesizedChunkResult = enqueueSynthesis(
        text = text,
        voice = voice,
        speechRate = speechRate,
        highPriority = highPriority,
    ) { samples, sampleRate ->
        val pcm16 = WavEncoder.writePcm16Wav(
            samples = samples,
            sampleRate = sampleRate,
            trailingSilenceMs = trailingSilenceMs,
            outputFile = outputFile,
        )
        val durationMs = ((pcm16.size.toLong() * 1000L) / sampleRate).coerceAtLeast(1L)
        SynthesizedChunkResult(
            wavFile = outputFile,
            sampleRate = sampleRate,
            durationMs = durationMs,
        )
    }

    suspend fun synthesizeToPcm(
        text: String,
        voice: ItalianVoice,
        speechRate: Float,
        trailingSilenceMs: Long,
        highPriority: Boolean = false,
    ): SynthesizedPcmResult = enqueueSynthesis(
        text = text,
        voice = voice,
        speechRate = speechRate,
        highPriority = highPriority,
    ) { samples, sampleRate ->
        val pcm16 = WavEncoder.encodePcm16(
            samples = samples,
            sampleRate = sampleRate,
            trailingSilenceMs = trailingSilenceMs,
        )
        val durationMs = ((pcm16.size.toLong() * 1000L) / sampleRate).coerceAtLeast(1L)
        SynthesizedPcmResult(
            pcm16 = pcm16,
            sampleRate = sampleRate,
            durationMs = durationMs,
        )
    }

    private suspend fun <T> enqueueSynthesis(
        text: String,
        voice: ItalianVoice,
        speechRate: Float,
        highPriority: Boolean,
        transform: (samples: FloatArray, sampleRate: Int) -> T,
    ): T {
        val coroutineCtx = currentCoroutineContext()
        val capturedUrgentEpoch = urgentEpoch.get()
        val deferred = CompletableDeferred<T>()

        val task = QueuedTask(
            priority = if (highPriority) PRIORITY_HIGH else PRIORITY_LOW,
            seq = sequenceGen.incrementAndGet(),
        ) {
            if (!coroutineCtx.isActive || (!highPriority && urgentEpoch.get() != capturedUrgentEpoch)) {
                deferred.cancel(CancellationException("Sintesi interrotta da richiesta prioritaria"))
                return@QueuedTask
            }

            runCatching {
                val engine = ensureEngineInitialized()
                val effectiveSpeed = (speechRate.coerceIn(0.75f, 2.0f) * NATURAL_CADENCE_FACTOR)
                    .coerceIn(0.70f, 2.0f)

                val audio = engine.generateWithCallback(
                    text = text,
                    sid = voice.speakerId,
                    speed = effectiveSpeed,
                ) { _ ->
                    if (!coroutineCtx.isActive || (!highPriority && urgentEpoch.get() != capturedUrgentEpoch)) {
                        0
                    } else {
                        1
                    }
                }

                if (!coroutineCtx.isActive || (!highPriority && urgentEpoch.get() != capturedUrgentEpoch)) {
                    throw CancellationException("Sintesi prefetch annullata")
                }

                val sampleRate = audio.sampleRate.takeIf { it > 0 } ?: DEFAULT_SAMPLE_RATE_HZ
                transform(audio.samples, sampleRate)
            }.fold(
                onSuccess = { deferred.complete(it) },
                onFailure = { deferred.completeExceptionally(it) },
            )
        }

        if (highPriority) {
            urgentEpoch.incrementAndGet()
        }
        queue.offer(task)
        return deferred.await()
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
        queue.offer(
            QueuedTask(priority = PRIORITY_HIGH, seq = sequenceGen.incrementAndGet()) {
                offlineTts?.free()
                offlineTts = null
            },
        )
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE_HZ = 24_000
        private const val NATURAL_CADENCE_FACTOR = 1.0f
        private const val PRIORITY_HIGH = 0
        private const val PRIORITY_LOW = 1
    }
}
