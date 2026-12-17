package com.arwen.core.tts

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Converte campioni PCM float [-1.0, 1.0] in campioni PCM16 mono o file WAV RIFF 16-bit mono,
 * applicando la pipeline di mastering audio e appendendo una pausa prosodica
 * naturale con comfort noise attenuato.
 */
object WavEncoder {

    private const val WAV_HEADER_BYTES = 44

    fun encodePcm16(
        samples: FloatArray,
        sampleRate: Int,
        trailingSilenceMs: Long,
    ): ShortArray {
        val trimmed = AudioMasteringProcessor.trimOuterSilence(samples, sampleRate)
        val mastered = AudioMasteringProcessor.process(trimmed, sampleRate)
        val silenceSamples = ((sampleRate * trailingSilenceMs) / 1000L).toInt().coerceAtLeast(0)
        val out = ShortArray(mastered.size + silenceSamples)

        for (i in mastered.indices) {
            out[i] = (mastered[i].coerceIn(-1f, 1f) * 32767f)
                .roundToInt()
                .coerceIn(-32768, 32767)
                .toShort()
        }

        if (silenceSamples > 0) {
            var rngState = 0x5EED1234L
            for (i in 0 until silenceSamples) {
                val (nextState, noiseSample) = AudioMasteringProcessor.nextComfortNoiseSample(rngState)
                rngState = nextState
                out[mastered.size + i] = noiseSample
            }
        }
        return out
    }

    fun readPcm16FromWav(wavFile: File): Pair<ShortArray, Int>? {
        if (!wavFile.isFile || wavFile.length() <= WAV_HEADER_BYTES) return null
        return runCatching {
            BufferedInputStream(FileInputStream(wavFile), 16 * 1024).use { input ->
                val header = ByteArray(WAV_HEADER_BYTES)
                var readHeader = 0
                while (readHeader < WAV_HEADER_BYTES) {
                    val n = input.read(header, readHeader, WAV_HEADER_BYTES - readHeader)
                    if (n <= 0) return@use null
                    readHeader += n
                }
                val headerBuf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val sampleRate = headerBuf.getInt(24).takeIf { it > 0 } ?: return@use null
                val pcmBytes = input.readBytes()
                val sampleCount = pcmBytes.size / 2
                val shorts = ShortArray(sampleCount)
                ByteBuffer.wrap(pcmBytes, 0, sampleCount * 2)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer()
                    .get(shorts)
                shorts to sampleRate
            }
        }.getOrNull()
    }

    fun writePcm16Wav(
        samples: FloatArray,
        sampleRate: Int,
        trailingSilenceMs: Long,
        outputFile: File,
    ): ShortArray {
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.${System.nanoTime()}.tmp")

        val pcm16 = encodePcm16(
            samples = samples,
            sampleRate = sampleRate,
            trailingSilenceMs = trailingSilenceMs,
        )
        val totalSamples = pcm16.size
        val dataByteSize = totalSamples * 2 // 16-bit mono
        val riffChunkSize = 36 + dataByteSize

        try {
            BufferedOutputStream(FileOutputStream(tempFile), 16 * 1024).use { out ->
                val header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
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
                for (sample in pcm16) {
                    pcmBuffer.putShort(sample)
                    if (!pcmBuffer.hasRemaining()) {
                        out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                        pcmBuffer.clear()
                    }
                }

                if (pcmBuffer.position() > 0) {
                    out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                    pcmBuffer.clear()
                }
            }
            if (outputFile.exists()) {
                outputFile.delete()
            }
            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
        return pcm16
    }
}
