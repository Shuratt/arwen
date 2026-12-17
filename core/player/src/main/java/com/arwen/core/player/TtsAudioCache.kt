package com.arwen.core.player

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gestisce sia la cache LRU temporanea (`cacheDir/tts_chunks/`) per lo sliding-window,
 * sia la cache persistente dei capitoli pre-generati offline (`filesDir/offline_chapters/`).
 */
@Singleton
class TtsAudioCache @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cacheDir: File by lazy {
        File(context.cacheDir, CHUNKS_DIR_NAME).apply { mkdirs() }
    }

    private val offlineChaptersDir: File by lazy {
        File(context.filesDir, OFFLINE_CHAPTERS_DIR_NAME).apply { mkdirs() }
    }

    private val lock = Any()

    fun fileFor(
        bookId: String,
        chapterIndex: Int,
        sentenceIndex: Int,
        voiceId: String,
        kokoroSpeed: Float,
        pauseAfterMs: Long,
        persistent: Boolean = false,
    ): File {
        val rateBucket = String.format(Locale.ROOT, "%.2f", kokoroSpeed)
        val name = "${bookId}_c${chapterIndex}_s${sentenceIndex}_${voiceId}_r${rateBucket}_p${pauseAfterMs}_v3.wav"
        return if (persistent) {
            File(File(offlineChaptersDir, "${bookId}_c$chapterIndex"), name)
        } else {
            File(cacheDir, name)
        }
    }

    fun getIfCached(
        bookId: String,
        chapterIndex: Int,
        sentenceIndex: Int,
        voiceId: String,
        kokoroSpeed: Float,
        pauseAfterMs: Long,
    ): File? = synchronized(lock) {
        val persistentFile = fileFor(
            bookId = bookId,
            chapterIndex = chapterIndex,
            sentenceIndex = sentenceIndex,
            voiceId = voiceId,
            kokoroSpeed = kokoroSpeed,
            pauseAfterMs = pauseAfterMs,
            persistent = true,
        )
        if (persistentFile.isFile && persistentFile.length() > WAV_HEADER_BYTES) {
            return persistentFile
        }
        val target = fileFor(
            bookId = bookId,
            chapterIndex = chapterIndex,
            sentenceIndex = sentenceIndex,
            voiceId = voiceId,
            kokoroSpeed = kokoroSpeed,
            pauseAfterMs = pauseAfterMs,
            persistent = false,
        )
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

    fun deleteBookCache(bookId: String) = synchronized(lock) {
        cacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("${bookId}_") }
            ?.forEach { it.delete() }
        offlineChaptersDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("${bookId}_c") }
            ?.forEach { it.deleteRecursively() }
    }

    fun clearAll() = synchronized(lock) {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val CHUNKS_DIR_NAME = "tts_chunks"
        const val OFFLINE_CHAPTERS_DIR_NAME = "offline_chapters"
        private const val WAV_HEADER_BYTES = 44L
        private const val MAX_CACHED_FILES = 72
        private const val MAX_CACHE_BYTES = 64L * 1024L * 1024L // 64 MB
    }
}
