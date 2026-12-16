package com.arwen.core.tts

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Converte campioni PCM float [-1.0, 1.0] in file WAV RIFF 16-bit mono,
 * applicando la pipeline di mastering audio e appendendo una pausa prosodica
 * naturale con comfort noise attenuato.
 */
object WavEncoder {

    fun writePcm16Wav(
        samples: FloatArray,
        sampleRate: Int,
        trailingSilenceMs: Long,
        outputFile: File,
    ) {
        outputFile.parentFile?.mkdirs()

        val trimmed = AudioMasteringProcessor.trimOuterSilence(samples, sampleRate)
        val mastered = AudioMasteringProcessor.process(trimmed, sampleRate)
        val silenceSamples = ((sampleRate * trailingSilenceMs) / 1000L).toInt().coerceAtLeast(0)
        val totalSamples = mastered.size + silenceSamples
        val dataByteSize = totalSamples * 2 // 16-bit mono
        val riffChunkSize = 36 + dataByteSize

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
            for (sample in mastered) {
                val int16 = (sample.coerceIn(-1f, 1f) * 32767f)
                    .roundToInt()
                    .coerceIn(-32768, 32767)
                    .toShort()
                pcmBuffer.putShort(int16)
                if (!pcmBuffer.hasRemaining()) {
                    out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                    pcmBuffer.clear()
                }
            }

            if (silenceSamples > 0) {
                var rngState = 0x5EED1234L
                for (i in 0 until silenceSamples) {
                    val (nextState, noiseSample) = AudioMasteringProcessor.nextComfortNoiseSample(rngState)
                    rngState = nextState
                    pcmBuffer.putShort(noiseSample)
                    if (!pcmBuffer.hasRemaining()) {
                        out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                        pcmBuffer.clear()
                    }
                }
            }

            if (pcmBuffer.position() > 0) {
                out.write(pcmBuffer.array(), 0, pcmBuffer.position())
                pcmBuffer.clear()
            }
        }
    }
}
