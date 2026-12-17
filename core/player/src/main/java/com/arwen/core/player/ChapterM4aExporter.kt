package com.arwen.core.player

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import android.provider.MediaStore
import com.arwen.core.tts.KokoroTtsSynthesizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Esporta un intero capitolo (sequenza di chunk WAV PCM 16-bit 24 kHz mono)
 * in un unico file audio `.m4a` (AAC-LC) salvato in `Music/Arwen/` tramite MediaStore,
 * utilizzando esclusivamente `MediaCodec` e `MediaMuxer` nativi Android (100% offline).
 */
@Singleton
class ChapterM4aExporter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun exportChapterToM4a(
        bookTitle: String,
        chapterTitle: String,
        wavFiles: List<File>,
        sampleRate: Int = KokoroTtsSynthesizer.DEFAULT_SAMPLE_RATE_HZ,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(wavFiles.isNotEmpty()) { "Nessun audio da esportare" }

            val safeBook = sanitizeFileName(bookTitle).take(48)
            val safeChapter = sanitizeFileName(chapterTitle).take(60)
            val displayName = "${safeBook}_${safeChapter}.m4a"

            val tempM4a = File(context.cacheDir, "export_${System.currentTimeMillis()}.m4a")
            try {
                encodeWavListToM4a(wavFiles, tempM4a, sampleRate)

                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.TITLE, chapterTitle)
                    put(MediaStore.Audio.Media.ALBUM, bookTitle)
                    put(MediaStore.Audio.Media.ARTIST, "Arwen")
                    put(
                        MediaStore.Audio.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MUSIC}/Arwen/$safeBook",
                    )
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Impossibile creare file in MediaStore")

                resolver.openOutputStream(itemUri)?.use { out ->
                    tempM4a.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: error("Impossibile scrivere in MediaStore")

                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)

                "Music/Arwen/$safeBook/$displayName"
            } finally {
                tempM4a.delete()
            }
        }
    }

    private fun encodeWavListToM4a(
        wavFiles: List<File>,
        outputFile: File,
        sampleRate: Int,
    ) {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            1,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()
        var presentationTimeUs = 0L
        var sawInputEos = false
        var sawOutputEos = false

        val pcmBuffer = ByteArray(4096)

        try {
            var fileIdx = 0
            var currentStream: FileInputStream? = null

            fun openNextWav(): Boolean {
                currentStream?.close()
                currentStream = null
                while (fileIdx < wavFiles.size) {
                    val f = wavFiles[fileIdx++]
                    if (f.isFile && f.length() > WAV_HEADER_SIZE) {
                        val fis = FileInputStream(f)
                        // Salta header WAV standard (44 byte)
                        var skipped = 0L
                        while (skipped < WAV_HEADER_SIZE) {
                            val s = fis.skip(WAV_HEADER_SIZE - skipped)
                            if (s <= 0) break
                            skipped += s
                        }
                        currentStream = fis
                        return true
                    }
                }
                return false
            }

            require(openNextWav()) { "Nessun file audio valido da esportare" }

            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inIndex)!!
                        inputBuffer.clear()

                        var bytesRead = -1
                        while (currentStream != null) {
                            val maxRead = minOf(pcmBuffer.size, inputBuffer.remaining()) and 1.inv()
                            if (maxRead <= 0) break
                            val read = currentStream!!.read(pcmBuffer, 0, maxRead)
                            if (read > 0) {
                                bytesRead = read
                                break
                            } else {
                                openNextWav()
                            }
                        }

                        if (bytesRead > 0) {
                            inputBuffer.put(pcmBuffer, 0, bytesRead)
                            val samples = bytesRead / 2
                            codec.queueInputBuffer(inIndex, 0, bytesRead, presentationTimeUs, 0)
                            presentationTimeUs += (samples.toLong() * 1_000_000L) / sampleRate.toLong()
                        } else {
                            codec.queueInputBuffer(
                                inIndex,
                                0,
                                0,
                                presentationTimeUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            sawInputEos = true
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        check(!muxerStarted) { "Format changed twice" }
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIndex >= 0 -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)!!
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuffer, bufferInfo)
                        }
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outIndex, false)
                        if (isEos) {
                            sawOutputEos = true
                        }
                    }
                }
            }
            currentStream?.close()
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("""[^a-zA-Z0-9àèéìòùÀÈÉÌÒÙ _-]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .ifEmpty { "Arwen" }

    companion object {
        private const val WAV_HEADER_SIZE = 44L
        private const val CODEC_TIMEOUT_US = 10_000L
    }
}
