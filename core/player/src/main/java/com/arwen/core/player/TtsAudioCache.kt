package com.arwen.core.player

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cache LRU su disco (`cacheDir/tts_chunks/`) per i chunk WAV sintetizzati da Kokoro.
 * Limita l'occupazione di spazio mantenendo disponibili i chunk recenti intorno alla posizione corrente.
 */
@Singleton
class TtsAudioCache @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cacheDir: File by lazy {
        File(context.cacheDir, CHUNKS_DIR_NAME).apply { mkdirs() }
    }

    private val lock = Any()

    fun fileFor(
        bookId: String,
        chapterIndex: Int,
        sentenceIndex: Int,
        voiceId: String,
        speechRate: Float,
    ): File {
        val rateBucket = String.format(Locale.ROOT, "%.2f", speechRate)
        val name = "${bookId}_c${chapterIndex}_s${sentenceIndex}_${voiceId}_r${rateBucket}.wav"
        return File(cacheDir, name)
    }

    fun getIfCached(
        bookId: String,
        chapterIndex: Int,
        sentenceIndex: Int,
        voiceId: String,
        speechRate: Float,
    ): File? = synchronized(lock) {
        val target = fileFor(bookId, chapterIndex, sentenceIndex, voiceId, speechRate)
        if (target.isFile && target.length() > WAV_HEADER_BYTES) {
            target.setLastModified(System.currentTimeMillis())
            target
        } else {
            null
        }
    }

    fun trimToBudget() = synchronized(lock) {
        val files = cacheDir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
            ?: return@synchronized

        var totalBytes = 0L
        files.forEachIndexed { index, file ->
            totalBytes += file.length()
            if (index >= MAX_CACHED_FILES || totalBytes > MAX_CACHE_BYTES) {
                file.delete()
            }
        }
    }

    fun clearAll() = synchronized(lock) {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val CHUNKS_DIR_NAME = "tts_chunks"
        private const val WAV_HEADER_BYTES = 44L
        private const val MAX_CACHED_FILES = 72
        private const val MAX_CACHE_BYTES = 64L * 1024L * 1024L // 64 MB
    }
}
