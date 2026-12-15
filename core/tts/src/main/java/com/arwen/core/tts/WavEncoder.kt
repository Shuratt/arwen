package com.arwen.core.tts

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Converte campioni PCM float [-1.0, 1.0] in file WAV RIFF 16-bit mono,
 * appendendo una pausa di silenzio prosodico (`trailingSilenceMs`) e un micro fade-out
 * finale sui campioni vocali per evitare click tra frasi consecutive.
 */
object WavEncoder {

    fun writePcm16Wav(
        samples: FloatArray,
        sampleRate: Int,
        trailingSilenceMs: Long,
        outputFile: File,
    ) {
        outputFile.parentFile?.mkdirs()

        val silenceSamples = ((sampleRate * trailingSilenceMs) / 1000L).toInt().coerceAtLeast(0)
        val totalSamples = samples.size + silenceSamples
        val dataByteSize = totalSamples * 2 // 16-bit mono
        val riffChunkSize = 36 + dataByteSize

        // Micro fade-out sugli ultimi 5 ms di voce per evitare discontinuità
        val fadeSamples = minOf((sampleRate * 5) / 1000, samples.size)

        BufferedOutputStream(FileOutputStream(outputFile), 16 * 1024).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(riffChunkSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // Subchunk1Size (PCM)
            header.putShort(1.toShort()) // AudioFormat = PCM
            header.putShort(1.toShort()) // NumChannels = 1 (Mono)
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2) // ByteRate
            header.putShort(2.toShort()) // BlockAlign
            header.putShort(16.toShort()) // BitsPerSample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataByteSize)
            out.write(header.array())

            val pcmBuffer = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
            val fadeStartIndex = samples.size - fadeSamples
            for (i in samples.indices) {
                var sample = samples[i].coerceIn(-1f, 1f)
                if (fadeSamples > 0 && i >= fadeStartIndex) {
                    val remaining = (samples.size - 1 - i).toFloat() / fadeSamples.toFloat()
                    sample *= remaining.coerceIn(0f, 1f)
                }
                val int16 = (sample * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                pcmBuffer.putShort(int16)
                if (!pcmBuffer.hasRemaining()) {
                    out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                    pcmBuffer.clear()
                }
            }

            if (pcmBuffer.position() > 0) {
                out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                pcmBuffer.clear()
            }

            if (silenceSamples > 0) {
                val zeroChunk = ByteArray(4096)
                var remainingZeroBytes = silenceSamples * 2
                while (remainingZeroBytes > 0) {
                    val toWrite = minOf(remainingZeroBytes, zeroChunk.size)
                    out.write(zeroChunk, 0, toWrite)
                    remainingZeroBytes -= toWrite
                }
            }
        }
    }
}
