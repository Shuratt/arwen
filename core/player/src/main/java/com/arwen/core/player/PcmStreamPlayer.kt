package com.arwen.core.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class PcmChunkPacket(
    val sentenceIndex: Int,
    val pcm16: ShortArray,
    val sampleRate: Int,
    val durationMs: Long,
    val startOffsetSamples: Int = 0,
)

/**
 * Motore di streaming PCM continuo basato su `AudioTrack` (`MODE_STREAM`).
 * Scrive i campioni PCM16 dei blocchi successivi nello stesso flusso audio continuo,
 * eliminando completamente i micro-stacchi tra un blocco e l'altro.
 */
class PcmStreamPlayer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onSentenceTransition: (sentenceIndex: Int, durationMs: Long) -> Unit,
    private val onProgressUpdate: (sentenceIndex: Int, positionMs: Long, durationMs: Long) -> Unit,
    private val onStreamEnded: () -> Unit,
    private val onPausedBySystem: () -> Unit,
) {
    private data class ChunkSpan(
        val sentenceIndex: Int,
        val startSample: Long,
        val endSample: Long,
        val initialOffsetMs: Long,
        val durationMs: Long,
    )

    private val audioManager: AudioManager by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var currentSampleRate: Int = 24_000

    @Volatile
    private var currentSpeedRatio: Float = 1.0f

    private val isPaused = AtomicBoolean(true)
    private val isActiveStream = AtomicBoolean(false)
    private val totalSamplesWritten = AtomicLong(0L)
    private val chunkSpans = CopyOnWriteArrayList<ChunkSpan>()

    private var writerJob: Job? = null
    private var monitorJob: Job? = null
    private var packetChannel: Channel<PcmChunkPacket>? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && !isPaused.get()) {
                pause()
                onPausedBySystem()
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (!isPaused.get()) {
                    pause()
                    onPausedBySystem()
                }
            }
        }
    }

    val isPlaying: Boolean
        get() = isActiveStream.get() && !isPaused.get()

    val hasActiveStream: Boolean
        get() = isActiveStream.get()

    fun startStream(
        firstPacket: PcmChunkPacket,
        speedRatio: Float,
        autoPlay: Boolean,
    ): Channel<PcmChunkPacket> {
        stop()

        currentSampleRate = firstPacket.sampleRate.takeIf { it > 0 } ?: 24_000
        currentSpeedRatio = speedRatio.coerceIn(0.6f, 2.0f)
        chunkSpans.clear()
        totalSamplesWritten.set(0L)
        isActiveStream.set(true)
        isPaused.set(!autoPlay)

        val track = createAudioTrack(currentSampleRate)
        audioTrack = track
        applySpeedToTrack(track, currentSpeedRatio)

        if (autoPlay) {
            requestFocusAndRegisterNoisy()
            track.play()
        }

        val channel = Channel<PcmChunkPacket>(capacity = STREAM_BUFFER_CHUNKS)
        packetChannel = channel
        channel.trySend(firstPacket)

        startWriterLoop(track, channel)
        startMonitorLoop(track)
        return channel
    }

    fun pause() {
        if (!isActiveStream.get()) return
        isPaused.set(true)
        runCatching { audioTrack?.pause() }
        unregisterNoisyReceiver()
        abandonAudioFocus()
    }

    fun resume() {
        if (!isActiveStream.get()) return
        val track = audioTrack ?: return
        requestFocusAndRegisterNoisy()
        applySpeedToTrack(track, currentSpeedRatio)
        isPaused.set(false)
        runCatching { track.play() }
    }

    fun setPlaybackSpeed(speedRatio: Float) {
        currentSpeedRatio = speedRatio.coerceIn(0.6f, 2.0f)
        audioTrack?.let { applySpeedToTrack(it, currentSpeedRatio) }
    }

    fun currentPositionMs(): Long {
        val track = audioTrack ?: return 0L
        val head = currentPlaybackHeadSamples(track)
        val span = findSpanForSample(head) ?: return 0L
        val elapsedSamples = (head - span.startSample).coerceAtLeast(0L)
        return (span.initialOffsetMs + (elapsedSamples * 1000L) / currentSampleRate)
            .coerceIn(0L, span.durationMs)
    }

    fun currentDurationMs(): Long {
        val track = audioTrack ?: return 0L
        val head = currentPlaybackHeadSamples(track)
        return findSpanForSample(head)?.durationMs ?: chunkSpans.firstOrNull()?.durationMs ?: 0L
    }

    fun stop() {
        isActiveStream.set(false)
        isPaused.set(true)
        writerJob?.cancel()
        writerJob = null
        monitorJob?.cancel()
        monitorJob = null
        packetChannel?.close()
        packetChannel = null
        chunkSpans.clear()
        totalSamplesWritten.set(0L)

        unregisterNoisyReceiver()
        abandonAudioFocus()

        val track = audioTrack
        audioTrack = null
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }

    private fun startWriterLoop(track: AudioTrack, channel: Channel<PcmChunkPacket>) {
        writerJob = scope.launch(Dispatchers.IO) {
            try {
                for (packet in channel) {
                    if (!isActive || !isActiveStream.get()) break

                    val safeOffset = packet.startOffsetSamples.coerceIn(0, packet.pcm16.size)
                    val samplesToWrite = packet.pcm16.size - safeOffset
                    if (samplesToWrite <= 0) continue

                    val spanStart = totalSamplesWritten.get()
                    val spanEnd = spanStart + samplesToWrite
                    val initialOffsetMs = (safeOffset.toLong() * 1000L) / packet.sampleRate.coerceAtLeast(1)
                    chunkSpans.add(
                        ChunkSpan(
                            sentenceIndex = packet.sentenceIndex,
                            startSample = spanStart,
                            endSample = spanEnd,
                            initialOffsetMs = initialOffsetMs,
                            durationMs = packet.durationMs,
                        ),
                    )
                    totalSamplesWritten.set(spanEnd)

                    var cursor = safeOffset
                    while (cursor < packet.pcm16.size && isActive && isActiveStream.get()) {
                        if (isPaused.get()) {
                            delay(25L)
                            continue
                        }
                        val count = minOf(WRITE_SLICE_SAMPLES, packet.pcm16.size - cursor)
                        val written = track.write(packet.pcm16, cursor, count, AudioTrack.WRITE_NON_BLOCKING)
                        if (written < 0) {
                            break
                        }
                        if (written == 0) {
                            delay(10L)
                        } else {
                            cursor += written
                        }
                    }
                }

                // Attende che l'AudioTrack termini di riprodurre i campioni già scritti nel buffer hardware
                if (isActive && isActiveStream.get()) {
                    val expectedEnd = totalSamplesWritten.get()
                    var stagnantTicks = 0
                    var lastHead = -1L
                    while (isActive && isActiveStream.get()) {
                        if (isPaused.get()) {
                            delay(40L)
                            continue
                        }
                        val head = currentPlaybackHeadSamples(track)
                        if (head >= expectedEnd) {
                            break
                        }
                        if (head == lastHead) {
                            stagnantTicks++
                            if (stagnantTicks > 25) break
                        } else {
                            stagnantTicks = 0
                            lastHead = head
                        }
                        delay(40L)
                    }
                    if (isActive && isActiveStream.get()) {
                        withContext(Dispatchers.Main.immediate) {
                            if (isActiveStream.get()) {
                                onStreamEnded()
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Cancellazione attesa su stop/seek
            }
        }
    }

    private fun startMonitorLoop(track: AudioTrack) {
        monitorJob = scope.launch {
            var lastReportedSentence = -1
            while (isActive && isActiveStream.get()) {
                delay(PROGRESS_POLL_INTERVAL_MS)
                if (!isActiveStream.get()) break
                if (isPaused.get()) continue

                val head = currentPlaybackHeadSamples(track)
                val span = findSpanForSample(head) ?: continue
                if (span.sentenceIndex != lastReportedSentence) {
                    lastReportedSentence = span.sentenceIndex
                    onSentenceTransition(span.sentenceIndex, span.durationMs)
                }
                val elapsedSamples = (head - span.startSample).coerceAtLeast(0L)
                val posMs = (span.initialOffsetMs + (elapsedSamples * 1000L) / currentSampleRate)
                    .coerceIn(0L, span.durationMs)
                onProgressUpdate(span.sentenceIndex, posMs, span.durationMs)
            }
        }
    }

    private fun findSpanForSample(samplePos: Long): ChunkSpan? {
        var lastSpan: ChunkSpan? = null
        for (span in chunkSpans) {
            lastSpan = span
            if (samplePos < span.endSample) {
                return span
            }
        }
        return lastSpan
    }

    private fun currentPlaybackHeadSamples(track: AudioTrack): Long =
        runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)

    private fun createAudioTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        val bufferBytes = maxOf(minBuf * 4, 32 * 1024)

        return AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun applySpeedToTrack(track: AudioTrack, speedRatio: Float) {
        runCatching {
            track.playbackParams = PlaybackParams()
                .setSpeed(speedRatio)
                .setPitch(1.0f)
        }
    }

    private fun requestFocusAndRegisterNoisy() {
        if (audioFocusRequest == null) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttributes)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        }
        if (!noisyReceiverRegistered) {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        }
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
            audioFocusRequest = null
        }
    }

    private fun unregisterNoisyReceiver() {
        if (noisyReceiverRegistered) {
            runCatching { context.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    companion object {
        private const val STREAM_BUFFER_CHUNKS = 6
        private const val WRITE_SLICE_SAMPLES = 2048
        private const val PROGRESS_POLL_INTERVAL_MS = 120L
    }
}
