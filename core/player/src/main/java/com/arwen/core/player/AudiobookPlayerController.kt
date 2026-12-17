package com.arwen.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arwen.core.database.dao.BookDao
import com.arwen.core.database.dao.BookmarkDao
import com.arwen.core.database.dao.ReadingProgressDao
import com.arwen.core.database.entity.BookEntity
import com.arwen.core.database.entity.BookmarkEntity
import com.arwen.core.database.entity.ReadingProgressEntity
import com.arwen.core.database.preferences.PlayerPreferencesRepository
import com.arwen.core.database.preferences.ReaderTheme
import com.arwen.core.ebook.ChapterNode
import com.arwen.core.ebook.EbookRepository
import com.arwen.core.ebook.ExtractedBlock
import com.arwen.core.tts.ItalianTextNormalizer
import com.arwen.core.tts.ItalianVoice
import com.arwen.core.tts.KokoroTtsSynthesizer
import com.arwen.core.tts.ProsodicPauseConfig
import com.arwen.core.tts.ProsodicSentenceChunker
import com.arwen.core.tts.ProsodicTextBlock
import com.arwen.core.tts.SpeechChunk
import com.arwen.core.tts.SynthesizedPcmResult
import com.arwen.core.tts.WavEncoder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("Disattivato", null),
    MIN_15("15 minuti", 15),
    MIN_30("30 minuti", 30),
    MIN_60("60 minuti", 60),
    END_OF_CHAPTER("Fine capitolo corrente", null),
}

data class ReaderSentence(
    val index: Int,
    val text: String,
    val displayText: String,
    val isHeading: Boolean,
    val isDialogue: Boolean,
    val pauseAfterMs: Long,
    val locatorJson: String,
)

data class AudiobookPlayerState(
    val book: BookEntity? = null,
    val chapterTree: List<ChapterNode> = emptyList(),
    val flatChapters: List<ChapterNode> = emptyList(),
    val currentChapterIndex: Int = 0,
    val sentences: List<ReaderSentence> = emptyList(),
    val currentSentenceIndex: Int = 0,
    val isLoadingBook: Boolean = false,
    val isSynthesizing: Boolean = false,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val currentDurationMs: Long = 0L,
    val activeVoice: ItalianVoice = ItalianVoice.SARA,
    val dualVoiceEnabled: Boolean = false,
    val pcmStreamingEnabled: Boolean = false,
    val speechRate: Float = 1.0f,
    val autoScrollEnabled: Boolean = true,
    val readerTheme: ReaderTheme = ReaderTheme.SYSTEM,
    val readerFontSizeSp: Float = 18f,
    val readerLineHeightMultiplier: Float = 1.55f,
    val readerUseSerifFont: Boolean = true,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingMs: Long? = null,
    val pregenerationProgress: Float? = null,
    val isExportingChapter: Boolean = false,
    val actionMessage: String? = null,
    val errorMessage: String? = null,
) {
    val currentChapter: ChapterNode?
        get() = flatChapters.getOrNull(currentChapterIndex)

    val currentSentence: ReaderSentence?
        get() = sentences.getOrNull(currentSentenceIndex)

    val chapterProgressFraction: Float
        get() = if (sentences.isEmpty()) 0f else (currentSentenceIndex + 1).toFloat() / sentences.size.toFloat()

    val totalProgression: Double
        get() {
            if (flatChapters.isEmpty()) return 0.0
            val chapterWeight = 1.0 / flatChapters.size.toDouble()
            val insideChapter = if (sentences.isEmpty()) 0.0 else (currentSentenceIndex.toDouble() / sentences.size.toDouble())
            return ((currentChapterIndex.toDouble() + insideChapter) * chapterWeight).coerceIn(0.0, 1.0)
        }

    val estimatedChapterRemainingMs: Long
        get() {
            if (sentences.isEmpty() || currentSentenceIndex !in sentences.indices) return 0L
            var totalMs = 0L
            for (i in currentSentenceIndex until sentences.size) {
                val s = sentences[i]
                // Stima ~13.5 caratteri/sec a velocità 1.0x + pausa prosodica
                val speechMs = ((s.text.length * 1000.0) / (13.5 * speechRate)).roundToLong()
                totalMs += speechMs + s.pauseAfterMs
            }
            return (totalMs - currentPositionMs).coerceAtLeast(0L)
        }
}

/**
 * Orchestratore centrale della riproduzione audiolibro:
 * - Carica i capitoli da Readium (`EbookRepository`) con consapevolezza dei dialoghi italiani.
 * - Esegue pre-sintesi Sliding-Window (`N..N+3`) e pre-generazione offline di interi capitoli.
 * - Supporta modalità Doppia Voce (Narratore + Dialoghi), esportazione `.m4a`, Android Auto,
 *   velocità alta fedeltà (Kokoro 0.85x–1.25x + ExoPlayer Sonic), Sleep Timer e Smart Rewind.
 */
@Singleton
class AudiobookPlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val readingProgressDao: ReadingProgressDao,
    private val bookmarkDao: BookmarkDao,
    private val preferencesRepository: PlayerPreferencesRepository,
    private val ebookRepository: EbookRepository,
    private val synthesizer: KokoroTtsSynthesizer,
    private val audioCache: TtsAudioCache,
    private val chapterM4aExporter: ChapterM4aExporter,
    private val autoBrowseRequestBus: AutoBrowseRequestBus,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queueMutex = Mutex()

    private val _state = MutableStateFlow(AudiobookPlayerState())
    val state: StateFlow<AudiobookPlayerState> = _state.asStateFlow()

    private var mediaController: MediaController? = null
    private var controllerDeferred: CompletableDeferred<MediaController>? = null

    private var activeNavigationJob: Job? = null
    private var prefetchJob: Job? = null
    private var pregenerateJob: Job? = null
    private var progressTickJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var lastPausedAtEpochMs: Long? = null
    private var queuedSentenceIndices: MutableList<Int> = mutableListOf()
    private var currentChapterRawBlocks: List<ExtractedBlock> = emptyList()
    private var currentPauseConfig: ProsodicPauseConfig = ProsodicPauseConfig()
    private var currentPcmStreamingEnabled: Boolean = false
    private var generationEpoch: Long = 0L
    private var lastPcmPersistEpochMs: Long = 0L

    private val pcmStreamPlayer = PcmStreamPlayer(
        context = context,
        scope = scope,
        onSentenceTransition = { sentenceIndex, durationMs ->
            val current = _state.value
            if (sentenceIndex != current.currentSentenceIndex && sentenceIndex in current.sentences.indices) {
                _state.update {
                    it.copy(
                        currentSentenceIndex = sentenceIndex,
                        currentPositionMs = 0L,
                        currentDurationMs = durationMs,
                    )
                }
                scope.launch { persistCurrentProgress() }
            }
        },
        onProgressUpdate = { sentenceIndex, positionMs, durationMs ->
            val current = _state.value
            if (current.pcmStreamingEnabled && !current.isSynthesizing) {
                _state.update {
                    it.copy(
                        currentSentenceIndex = sentenceIndex.coerceIn(0, (it.sentences.size - 1).coerceAtLeast(0)),
                        currentPositionMs = positionMs,
                        currentDurationMs = durationMs,
                    )
                }
                val now = System.currentTimeMillis()
                if (now - lastPcmPersistEpochMs >= AUTO_SAVE_INTERVAL_MS) {
                    lastPcmPersistEpochMs = now
                    scope.launch { persistCurrentProgress() }
                }
            }
        },
        onStreamEnded = {
            handlePcmStreamEnded()
        },
        onPausedBySystem = {
            lastPausedAtEpochMs = System.currentTimeMillis()
            _state.update {
                it.copy(
                    isPlaying = false,
                    currentPositionMs = pcmStreamPlayerCurrentPos(),
                )
            }
            scope.launch { persistCurrentProgress() }
        },
    )

    init {
        scope.launch {
            preferencesRepository.preferences.collect { prefs ->
                val newPauseConfig = ProsodicPauseConfig(
                    clauseMs = prefs.pauseClauseMs,
                    sentenceMs = prefs.pauseSentenceMs,
                    exclamationQuestionMs = prefs.pauseExclamationQuestionMs,
                    dialogueTurnMs = prefs.pauseDialogueTurnMs,
                    ellipsisMs = prefs.pauseEllipsisMs,
                    paragraphMs = prefs.pauseParagraphMs,
                    chapterTitleMs = prefs.pauseChapterTitleMs,
                )
                val pauseConfigChanged = newPauseConfig != currentPauseConfig
                currentPauseConfig = newPauseConfig

                val pcmModeChanged = prefs.pcmStreamingEnabled != currentPcmStreamingEnabled
                currentPcmStreamingEnabled = prefs.pcmStreamingEnabled

                val newVoice = ItalianVoice.fromId(prefs.voiceId)
                val oldState = _state.value
                _state.update {
                    it.copy(
                        activeVoice = newVoice,
                        dualVoiceEnabled = prefs.dualVoiceEnabled,
                        pcmStreamingEnabled = prefs.pcmStreamingEnabled,
                        speechRate = prefs.speechRate,
                        autoScrollEnabled = prefs.autoScrollEnabled,
                        readerTheme = prefs.readerTheme,
                        readerFontSizeSp = prefs.readerFontSizeSp,
                        readerLineHeightMultiplier = prefs.readerLineHeightMultiplier,
                        readerUseSerifFont = prefs.readerUseSerifFont,
                    )
                }

                if ((pauseConfigChanged || pcmModeChanged) && currentChapterRawBlocks.isNotEmpty()) {
                    val rebuilt = buildReaderSentences(
                        blocks = currentChapterRawBlocks,
                        splitDialogues = prefs.dualVoiceEnabled,
                        pauseConfig = newPauseConfig,
                        preferLargerChunks = !prefs.pcmStreamingEnabled,
                    )
                    val clampedIdx = oldState.currentSentenceIndex
                        .coerceIn(0, (rebuilt.size - 1).coerceAtLeast(0))
                    _state.update { it.copy(sentences = rebuilt, currentSentenceIndex = clampedIdx) }

                    if (pcmModeChanged) {
                        val wasPlaying = oldState.isPlaying
                        ++generationEpoch
                        prefetchJob?.cancel()
                        pcmStreamPlayer.stop()
                        mediaController?.pause()
                        if (wasPlaying && rebuilt.isNotEmpty()) {
                            prepareAndStartSentence(
                                sentenceIndex = clampedIdx,
                                seekPositionMs = 0L,
                                autoPlay = true,
                            )
                        }
                    }
                }
            }
        }
        scope.launch {
            autoBrowseRequestBus.requests.collect { req ->
                if (_state.value.book?.id != req.bookId) {
                    openBook(req.bookId)
                }
                loadChapterInternal(
                    chapterIndex = req.chapterIndex,
                    initialSentenceIndex = 0,
                    initialPositionMs = 0L,
                    autoPlay = true,
                )
            }
        }
    }

    suspend fun openBook(bookId: String) {
        val current = _state.value
        if (current.book?.id == bookId && current.sentences.isNotEmpty() && current.errorMessage == null) {
            withContext(Dispatchers.IO) {
                bookDao.updateLastOpened(bookId, System.currentTimeMillis())
            }
            return
        }
        val book = withContext(Dispatchers.IO) { bookDao.getBookById(bookId) } ?: return
        activeNavigationJob?.cancel()
        pregenerateJob?.cancel()
        _state.update {
            it.copy(
                book = book,
                isLoadingBook = true,
                pregenerationProgress = null,
                errorMessage = null,
            )
        }

        withContext(Dispatchers.IO) {
            bookDao.updateLastOpened(bookId, System.currentTimeMillis())
        }

        val treeResult = ebookRepository.loadChapterTree(book.safUri)
        if (treeResult.isFailure) {
            _state.update {
                it.copy(
                    isLoadingBook = false,
                    errorMessage = treeResult.exceptionOrNull()?.message
                        ?: "Errore durante l'apertura del libro",
                )
            }
            return
        }

        val tree = treeResult.getOrThrow()
        val flat = ebookRepository.flattenChapters(tree)
        val savedProgress = withContext(Dispatchers.IO) { readingProgressDao.getProgress(bookId) }

        val targetChapterIndex = savedProgress?.let { progress ->
            val idx = flat.indexOfFirst { it.href == progress.chapterHref }
            if (idx >= 0) idx else 0
        } ?: 0

        val targetSentenceIndex = savedProgress?.sentenceIndex ?: 0
        val targetPositionMs = savedProgress?.audioPositionMs ?: 0L

        _state.update {
            it.copy(
                chapterTree = tree,
                flatChapters = flat,
            )
        }

        loadChapterInternal(
            chapterIndex = targetChapterIndex,
            initialSentenceIndex = targetSentenceIndex,
            initialPositionMs = targetPositionMs,
            autoPlay = false,
        )
    }

    fun selectChapter(chapterIndex: Int, autoPlay: Boolean = true) {
        activeNavigationJob?.cancel()
        activeNavigationJob = scope.launch {
            loadChapterInternal(
                chapterIndex = chapterIndex,
                initialSentenceIndex = 0,
                initialPositionMs = 0L,
                autoPlay = autoPlay,
            )
        }
    }

    fun nextChapter() {
        val current = _state.value
        val next = current.currentChapterIndex + 1
        if (next < current.flatChapters.size) {
            selectChapter(next, autoPlay = true)
        }
    }

    fun previousChapter() {
        val current = _state.value
        val prev = current.currentChapterIndex - 1
        if (prev >= 0) {
            selectChapter(prev, autoPlay = true)
        }
    }

    fun playSentence(sentenceIndex: Int) {
        val current = _state.value
        if (sentenceIndex !in current.sentences.indices) return
        activeNavigationJob?.cancel()
        activeNavigationJob = scope.launch {
            prepareAndStartSentence(
                sentenceIndex = sentenceIndex,
                seekPositionMs = 0L,
                autoPlay = true,
            )
        }
    }

    fun togglePlayPause() {
        scope.launch {
            if (_state.value.isSynthesizing) {
                activeNavigationJob?.cancel()
                prefetchJob?.cancel()
                ++generationEpoch
                pcmStreamPlayer.stop()
                mediaController?.pause()
                _state.update { it.copy(isSynthesizing = false, isPlaying = false) }
                return@launch
            }
            if (_state.value.pcmStreamingEnabled) {
                if (pcmStreamPlayer.isPlaying) {
                    pausePcmInternal()
                } else {
                    resumeOrStartPcmPlayback()
                }
                return@launch
            }
            val controller = ensureMediaController()
            if (controller.isPlaying) {
                pauseInternal(controller)
            } else {
                resumeOrStartPlayback(controller)
            }
        }
    }

    fun persistProgressNow() {
        scope.launch {
            if (_state.value.pcmStreamingEnabled) {
                if (pcmStreamPlayer.hasActiveStream) {
                    _state.update {
                        it.copy(currentPositionMs = pcmStreamPlayer.currentPositionMs().coerceAtLeast(0L))
                    }
                }
            } else {
                mediaController?.let { controller ->
                    _state.update {
                        it.copy(currentPositionMs = controller.currentPosition.coerceAtLeast(0L))
                    }
                }
            }
            persistCurrentProgress()
        }
    }

    fun seekBackward15s() {
        seekRelativeMs(-15_000L)
    }

    fun seekForward30s() {
        seekRelativeMs(30_000L)
    }

    fun setVoice(voice: ItalianVoice) {
        if (_state.value.activeVoice == voice) return
        activeNavigationJob?.cancel()
        activeNavigationJob = scope.launch {
            val wasPlaying = _state.value.isPlaying
            val sentenceIndex = _state.value.currentSentenceIndex
            _state.update { it.copy(activeVoice = voice) }
            preferencesRepository.setVoiceId(voice.id)
            if (_state.value.sentences.isNotEmpty()) {
                prepareAndStartSentence(sentenceIndex, seekPositionMs = 0L, autoPlay = wasPlaying)
            }
        }
    }

    fun toggleDualVoice() {
        val next = !_state.value.dualVoiceEnabled
        scope.launch {
            val wasPlaying = _state.value.isPlaying
            val oldSentenceIdx = _state.value.currentSentenceIndex
            _state.update { it.copy(dualVoiceEnabled = next) }
            preferencesRepository.setDualVoiceEnabled(next)
            if (currentChapterRawBlocks.isNotEmpty()) {
                val rebuilt = buildReaderSentences(currentChapterRawBlocks, splitDialogues = next)
                val clampedIdx = oldSentenceIdx.coerceIn(0, (rebuilt.size - 1).coerceAtLeast(0))
                _state.update { it.copy(sentences = rebuilt, currentSentenceIndex = clampedIdx) }
                if (rebuilt.isNotEmpty()) {
                    prepareAndStartSentence(clampedIdx, seekPositionMs = 0L, autoPlay = wasPlaying)
                }
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 2.0f)
        val oldRate = _state.value.speechRate
        if (oldRate == clamped) return

        val oldBucket = kokoroSpeedBucket(oldRate)
        val newBucket = kokoroSpeedBucket(clamped)

        activeNavigationJob?.cancel()
        activeNavigationJob = scope.launch {
            _state.update { it.copy(speechRate = clamped) }
            preferencesRepository.setSpeechRate(clamped)

            if (_state.value.pcmStreamingEnabled) {
                pcmStreamPlayer.setPlaybackSpeed(playbackSpeedRatio(clamped))
            } else {
                val controller = ensureMediaController()
                applyPlaybackSpeed(controller, clamped)
            }

            // Se il bucket Kokoro non cambia (es. 1.30x -> 1.50x -> 1.75x -> 2.00x), nessuna ri-sintesi!
            if (oldBucket != newBucket && _state.value.sentences.isNotEmpty()) {
                val wasPlaying = _state.value.isPlaying
                val sentenceIndex = _state.value.currentSentenceIndex
                prepareAndStartSentence(sentenceIndex, seekPositionMs = 0L, autoPlay = wasPlaying)
            }
        }
    }

    fun toggleAutoScroll() {
        val next = !_state.value.autoScrollEnabled
        _state.update { it.copy(autoScrollEnabled = next) }
        scope.launch {
            preferencesRepository.setAutoScrollEnabled(next)
        }
    }

    fun setReaderTheme(theme: ReaderTheme) {
        _state.update { it.copy(readerTheme = theme) }
        scope.launch { preferencesRepository.setReaderTheme(theme) }
    }

    fun setReaderFontSizeSp(sizeSp: Float) {
        val clamped = sizeSp.coerceIn(15f, 24f)
        _state.update { it.copy(readerFontSizeSp = clamped) }
        scope.launch { preferencesRepository.setReaderFontSizeSp(clamped) }
    }

    fun setReaderLineHeightMultiplier(multiplier: Float) {
        val clamped = multiplier.coerceIn(1.3f, 1.8f)
        _state.update { it.copy(readerLineHeightMultiplier = clamped) }
        scope.launch { preferencesRepository.setReaderLineHeightMultiplier(clamped) }
    }

    fun toggleReaderSerifFont() {
        val next = !_state.value.readerUseSerifFont
        _state.update { it.copy(readerUseSerifFont = next) }
        scope.launch { preferencesRepository.setReaderUseSerifFont(next) }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        _state.update {
            it.copy(
                sleepTimerOption = option,
                sleepTimerRemainingMs = option.minutes?.let { min -> min * 60_000L },
            )
        }

        val minutes = option.minutes ?: return
        sleepTimerJob = scope.launch {
            var remainingMs = minutes * 60_000L
            while (remainingMs > 0L && isActive) {
                delay(1_000L)
                remainingMs = (remainingMs - 1_000L).coerceAtLeast(0L)
                _state.update { it.copy(sleepTimerRemainingMs = remainingMs) }
            }
            if (isActive) {
                if (_state.value.pcmStreamingEnabled) {
                    pausePcmInternal()
                } else {
                    mediaController?.let { pauseInternal(it) }
                }
                _state.update {
                    it.copy(
                        sleepTimerOption = SleepTimerOption.OFF,
                        sleepTimerRemainingMs = null,
                    )
                }
            }
        }
    }

    fun pregenerateCurrentChapter() {
        if (pregenerateJob?.isActive == true) return
        val snapshot = _state.value
        val book = snapshot.book ?: return
        val sentences = snapshot.sentences
        if (sentences.isEmpty()) return

        pregenerateJob = scope.launch {
            _state.update { it.copy(pregenerationProgress = 0f, actionMessage = null) }
            val kokoroSpeed = kokoroSpeedBucket(snapshot.speechRate)
            var successCount = 0
            var failedCount = 0
            sentences.forEachIndexed { idx, sentence ->
                if (!isActive) return@launch
                val voice = resolveVoiceForSentence(sentence, snapshot.activeVoice, snapshot.dualVoiceEnabled)
                val res = runCatching {
                    val persistentTarget = audioCache.fileFor(
                        bookId = book.id,
                        chapterIndex = snapshot.currentChapterIndex,
                        sentenceIndex = sentence.index,
                        voiceId = voice.id,
                        kokoroSpeed = kokoroSpeed,
                        pauseAfterMs = sentence.pauseAfterMs,
                        persistent = true,
                    )
                    if (!persistentTarget.isFile || persistentTarget.length() <= 44L) {
                        synthesizer.synthesizeToWav(
                            text = sentence.text,
                            voice = voice,
                            speechRate = kokoroSpeed,
                            trailingSilenceMs = sentence.pauseAfterMs,
                            outputFile = persistentTarget,
                        )
                    }
                }
                if (res.isSuccess) {
                    successCount++
                } else {
                    val err = res.exceptionOrNull()
                    if (err is kotlinx.coroutines.CancellationException) {
                        _state.update { it.copy(pregenerationProgress = null) }
                        return@launch
                    }
                    failedCount++
                }
                _state.update {
                    it.copy(pregenerationProgress = (idx + 1).toFloat() / sentences.size.toFloat())
                }
            }
            val msg = if (failedCount == 0) {
                "Capitolo preparato offline ($successCount frasi pronte)"
            } else {
                "Preparazione completata: $successCount riuscite, $failedCount non riuscite"
            }
            _state.update {
                it.copy(
                    pregenerationProgress = null,
                    actionMessage = msg,
                )
            }
        }
    }

    fun cancelPregeneration() {
        pregenerateJob?.cancel()
        _state.update { it.copy(pregenerationProgress = null) }
    }

    fun exportCurrentChapterToM4a() {
        val snapshot = _state.value
        if (snapshot.isExportingChapter) return
        val book = snapshot.book ?: return
        val chapter = snapshot.currentChapter ?: return
        val sentences = snapshot.sentences
        if (sentences.isEmpty()) return

        scope.launch {
            _state.update { it.copy(isExportingChapter = true, actionMessage = null) }
            val result = runCatching {
                val kokoroSpeed = kokoroSpeedBucket(snapshot.speechRate)
                val wavFiles = mutableListOf<File>()

                for (sentence in sentences) {
                    val voice = resolveVoiceForSentence(sentence, snapshot.activeVoice, snapshot.dualVoiceEnabled)
                    val file = synthesizeSentenceIfNeeded(
                        book = book,
                        chapterIndex = snapshot.currentChapterIndex,
                        sentence = sentence,
                        voice = voice,
                        kokoroSpeed = kokoroSpeed,
                        persistent = true,
                    )
                    wavFiles += file
                }

                chapterM4aExporter.exportChapterToM4a(
                    bookTitle = book.title,
                    chapterTitle = chapter.title,
                    wavFiles = wavFiles,
                ).getOrThrow()
            }

            _state.update {
                it.copy(
                    isExportingChapter = false,
                    actionMessage = result.fold(
                        onSuccess = { path -> "Esportato in $path" },
                        onFailure = { err -> "Errore esportazione: ${err.message}" },
                    ),
                )
            }
        }
    }

    fun dismissActionMessage() {
        _state.update { it.copy(actionMessage = null) }
    }

    fun dismissErrorMessage() {
        _state.update { it.copy(errorMessage = null) }
    }

    suspend fun onBookDeleted(bookId: String, coverPath: String?) {
        if (_state.value.book?.id == bookId) {
            ++generationEpoch
            activeNavigationJob?.cancel()
            prefetchJob?.cancel()
            pregenerateJob?.cancel()
            progressTickJob?.cancel()
            sleepTimerJob?.cancel()
            synthesizer.preemptLowPriorityTasks()
            pcmStreamPlayer.stop()
            mediaController?.stop()
            mediaController?.clearMediaItems()
            currentChapterRawBlocks = emptyList()
            _state.update { AudiobookPlayerState() }
        }
        withContext(Dispatchers.IO) {
            audioCache.deleteBookCache(bookId)
            coverPath?.let { File(it).takeIf(File::isFile)?.delete() }
        }
    }

    suspend fun addBookmark(note: String = "") {
        val current = _state.value
        val book = current.book ?: return
        val chapter = current.currentChapter ?: return
        val sentence = current.currentSentence ?: return

        withContext(Dispatchers.IO) {
            bookmarkDao.insert(
                BookmarkEntity(
                    bookId = book.id,
                    chapterHref = chapter.href,
                    chapterTitle = chapter.title,
                    sentenceIndex = sentence.index,
                    excerpt = sentence.displayText.take(160),
                    note = note.trim(),
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun jumpToBookmark(bookmark: BookmarkEntity) {
        activeNavigationJob?.cancel()
        activeNavigationJob = scope.launch {
            val current = _state.value
            val chapterIdx = current.flatChapters.indexOfFirst { it.href == bookmark.chapterHref }
            if (chapterIdx >= 0) {
                if (chapterIdx == current.currentChapterIndex) {
                    prepareAndStartSentence(bookmark.sentenceIndex, seekPositionMs = 0L, autoPlay = true)
                } else {
                    loadChapterInternal(
                        chapterIndex = chapterIdx,
                        initialSentenceIndex = bookmark.sentenceIndex,
                        initialPositionMs = 0L,
                        autoPlay = true,
                    )
                }
            }
        }
    }

    private suspend fun loadChapterInternal(
        chapterIndex: Int,
        initialSentenceIndex: Int,
        initialPositionMs: Long,
        autoPlay: Boolean,
    ) {
        val current = _state.value
        val book = current.book ?: return
        val chapter = current.flatChapters.getOrNull(chapterIndex) ?: return
        val nextChapter = current.flatChapters.getOrNull(chapterIndex + 1)

        val currentEpoch = ++generationEpoch
        prefetchJob?.cancel()
        pregenerateJob?.cancel()
        synthesizer.preemptLowPriorityTasks()
        pcmStreamPlayer.stop()
        mediaController?.pause()
        progressTickJob?.cancel()

        _state.update {
            it.copy(
                isLoadingBook = true,
                isSynthesizing = false,
                isPlaying = false,
                currentChapterIndex = chapterIndex,
                pregenerationProgress = null,
                errorMessage = null,
            )
        }

        val blocksResult = ebookRepository.extractChapterBlocks(
            safUri = book.safUri,
            chapterHref = chapter.href,
            chapterTitle = chapter.title,
            nextChapterHref = nextChapter?.href,
        )

        if (blocksResult.isFailure) {
            _state.update {
                it.copy(
                    isLoadingBook = false,
                    errorMessage = blocksResult.exceptionOrNull()?.message
                        ?: "Impossibile estrarre il testo del capitolo",
                )
            }
            return
        }

        val blocks = blocksResult.getOrThrow()
        currentChapterRawBlocks = blocks
        val readerSentences = buildReaderSentences(blocks, splitDialogues = _state.value.dualVoiceEnabled)
        val clampedSentenceIndex = initialSentenceIndex.coerceIn(
            0,
            (readerSentences.size - 1).coerceAtLeast(0),
        )

        _state.update {
            it.copy(
                isLoadingBook = false,
                sentences = readerSentences,
                currentSentenceIndex = clampedSentenceIndex,
                currentPositionMs = initialPositionMs,
            )
        }

        if (readerSentences.isNotEmpty() && autoPlay) {
            prepareAndStartSentence(
                sentenceIndex = clampedSentenceIndex,
                seekPositionMs = initialPositionMs,
                autoPlay = true,
            )
        } else {
            persistCurrentProgress()
            if (readerSentences.isNotEmpty() && !_state.value.pcmStreamingEnabled) {
                launchChapterOpenWarmupPrefetch(
                    startSentenceIndex = clampedSentenceIndex,
                    epoch = currentEpoch,
                )
            }
        }
    }

    private fun buildReaderSentences(
        blocks: List<ExtractedBlock>,
        splitDialogues: Boolean,
        pauseConfig: ProsodicPauseConfig = currentPauseConfig,
        preferLargerChunks: Boolean = !_state.value.pcmStreamingEnabled,
    ): List<ReaderSentence> {
        if (blocks.isEmpty()) return emptyList()
        val prosodicBlocks = mutableListOf<ProsodicTextBlock>()
        val sourceIndices = mutableListOf<Int>()

        blocks.forEachIndexed { blockIdx, block ->
            if (!splitDialogues || block.isHeading) {
                prosodicBlocks += ProsodicTextBlock(
                    text = block.normalizedText,
                    isHeading = block.isHeading,
                    isDialogue = false,
                )
                sourceIndices += blockIdx
            } else {
                val segments = ItalianTextNormalizer.extractDialogueAwareSegments(block.rawText)
                if (segments.isEmpty()) {
                    prosodicBlocks += ProsodicTextBlock(
                        text = block.normalizedText,
                        isHeading = false,
                        isDialogue = false,
                    )
                    sourceIndices += blockIdx
                } else {
                    for (seg in segments) {
                        prosodicBlocks += ProsodicTextBlock(
                            text = seg.text,
                            isHeading = false,
                            isDialogue = seg.isDialogue,
                        )
                        sourceIndices += blockIdx
                    }
                }
            }
        }

        val chunks: List<SpeechChunk> = ProsodicSentenceChunker.chunk(
            blocks = prosodicBlocks,
            pauseConfig = pauseConfig,
            preferLargerChunks = preferLargerChunks,
        )
        return chunks.map { chunk ->
            val rawBlockIdx = sourceIndices.getOrElse(chunk.sourceBlockIndex) { 0 }
            val sourceBlock = blocks.getOrNull(rawBlockIdx)
            ReaderSentence(
                index = chunk.index,
                text = chunk.text,
                displayText = chunk.text,
                isHeading = chunk.isHeading,
                isDialogue = chunk.isDialogue,
                pauseAfterMs = chunk.pauseAfterMs,
                locatorJson = sourceBlock?.locatorJson ?: "{}",
            )
        }
    }

    private suspend fun resumeOrStartPlayback(controller: MediaController) {
        val current = _state.value
        if (current.sentences.isEmpty()) return

        val pausedAt = lastPausedAtEpochMs
        val shouldSmartRewind = pausedAt != null &&
            (System.currentTimeMillis() - pausedAt) > SMART_REWIND_THRESHOLD_MS

        if (controller.mediaItemCount == 0) {
            val targetPos = if (shouldSmartRewind) {
                (current.currentPositionMs - SMART_REWIND_MS).coerceAtLeast(0L)
            } else {
                current.currentPositionMs
            }
            prepareAndStartSentence(
                sentenceIndex = current.currentSentenceIndex,
                seekPositionMs = targetPos,
                autoPlay = true,
            )
            return
        }

        if (shouldSmartRewind) {
            val rewound = (controller.currentPosition - SMART_REWIND_MS).coerceAtLeast(0L)
            controller.seekTo(rewound)
        }
        applyPlaybackSpeed(controller, current.speechRate)
        lastPausedAtEpochMs = null
        controller.play()
        startProgressTicker()
    }

    private suspend fun pauseInternal(controller: MediaController) {
        controller.pause()
        lastPausedAtEpochMs = System.currentTimeMillis()
        progressTickJob?.cancel()
        _state.update {
            it.copy(
                isPlaying = false,
                currentPositionMs = controller.currentPosition.coerceAtLeast(0L),
            )
        }
        persistCurrentProgress()
    }

    private suspend fun resumeOrStartPcmPlayback() {
        val current = _state.value
        if (current.sentences.isEmpty()) return

        val pausedAt = lastPausedAtEpochMs
        val shouldSmartRewind = pausedAt != null &&
            (System.currentTimeMillis() - pausedAt) > SMART_REWIND_THRESHOLD_MS

        if (!pcmStreamPlayer.hasActiveStream) {
            val targetPos = if (shouldSmartRewind) {
                (current.currentPositionMs - SMART_REWIND_MS).coerceAtLeast(0L)
            } else {
                current.currentPositionMs
            }
            prepareAndStartSentence(
                sentenceIndex = current.currentSentenceIndex,
                seekPositionMs = targetPos,
                autoPlay = true,
            )
            return
        }

        if (shouldSmartRewind) {
            val rewound = (pcmStreamPlayer.currentPositionMs() - SMART_REWIND_MS).coerceAtLeast(0L)
            prepareAndStartSentence(
                sentenceIndex = current.currentSentenceIndex,
                seekPositionMs = rewound,
                autoPlay = true,
            )
            return
        }

        pcmStreamPlayer.setPlaybackSpeed(playbackSpeedRatio(current.speechRate))
        lastPausedAtEpochMs = null
        pcmStreamPlayer.resume()
        _state.update { it.copy(isPlaying = true) }
    }

    private suspend fun pausePcmInternal() {
        pcmStreamPlayer.pause()
        lastPausedAtEpochMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                isPlaying = false,
                currentPositionMs = pcmStreamPlayerCurrentPos(),
            )
        }
        persistCurrentProgress()
    }

    private fun pcmStreamPlayerCurrentPos(): Long =
        if (pcmStreamPlayer.hasActiveStream) pcmStreamPlayer.currentPositionMs().coerceAtLeast(0L) else 0L

    private suspend fun prepareAndStartSentence(
        sentenceIndex: Int,
        seekPositionMs: Long,
        autoPlay: Boolean,
    ) {
        val currentEpoch = ++generationEpoch
        prefetchJob?.cancel()
        synthesizer.preemptLowPriorityTasks()

        val stateSnapshot = _state.value
        val book = stateSnapshot.book ?: return
        val sentence = stateSnapshot.sentences.getOrNull(sentenceIndex) ?: return

        pcmStreamPlayer.stop()
        mediaController?.pause()
        progressTickJob?.cancel()
        queueMutex.withLock {
            queuedSentenceIndices.clear()
        }

        _state.update {
            it.copy(
                currentSentenceIndex = sentenceIndex,
                currentPositionMs = seekPositionMs.coerceAtLeast(0L),
                isSynthesizing = true,
                isPlaying = false,
                errorMessage = null,
            )
        }

        val kokoroSpeed = kokoroSpeedBucket(stateSnapshot.speechRate)
        val voice = resolveVoiceForSentence(
            sentence = sentence,
            narratorVoice = stateSnapshot.activeVoice,
            dualVoiceEnabled = stateSnapshot.dualVoiceEnabled,
        )

        if (stateSnapshot.pcmStreamingEnabled) {
            val pcmResult = runCatching {
                synthesizeSentenceToPcm(
                    book = book,
                    chapterIndex = stateSnapshot.currentChapterIndex,
                    sentence = sentence,
                    voice = voice,
                    kokoroSpeed = kokoroSpeed,
                    highPriority = true,
                )
            }.getOrElse { err ->
                if (err is kotlinx.coroutines.CancellationException) {
                    if (currentEpoch == generationEpoch) {
                        _state.update { it.copy(isSynthesizing = false, isPlaying = false) }
                    }
                    return
                }
                if (currentEpoch == generationEpoch) {
                    _state.update {
                        it.copy(
                            isSynthesizing = false,
                            isPlaying = false,
                            errorMessage = err.message ?: "Errore durante la sintesi vocale Kokoro",
                        )
                    }
                }
                return
            }

            if (currentEpoch != generationEpoch) return

            val safeSeekMs = seekPositionMs.coerceIn(0L, pcmResult.durationMs)
            val startOffsetSamples = ((safeSeekMs * pcmResult.sampleRate) / 1000L).toInt()
            val channel = pcmStreamPlayer.startStream(
                firstPacket = PcmChunkPacket(
                    sentenceIndex = sentenceIndex,
                    pcm16 = pcmResult.pcm16,
                    sampleRate = pcmResult.sampleRate,
                    durationMs = pcmResult.durationMs,
                    startOffsetSamples = startOffsetSamples,
                ),
                speedRatio = playbackSpeedRatio(stateSnapshot.speechRate),
                autoPlay = autoPlay,
            )
            if (autoPlay) {
                lastPausedAtEpochMs = null
            }

            _state.update {
                it.copy(
                    isSynthesizing = false,
                    isPlaying = autoPlay,
                    currentPositionMs = safeSeekMs,
                    currentDurationMs = pcmResult.durationMs,
                )
            }
            persistCurrentProgress()
            launchPcmStreamProducer(
                startSentenceIndex = sentenceIndex,
                epoch = currentEpoch,
                channel = channel,
            )
            return
        }

        val controller = ensureMediaController()
        val wavFile = runCatching {
            synthesizeSentenceIfNeeded(
                book = book,
                chapterIndex = stateSnapshot.currentChapterIndex,
                sentence = sentence,
                voice = voice,
                kokoroSpeed = kokoroSpeed,
                persistent = false,
                highPriority = true,
            )
        }.getOrElse { err ->
            if (err is kotlinx.coroutines.CancellationException) {
                if (currentEpoch == generationEpoch) {
                    _state.update { it.copy(isSynthesizing = false, isPlaying = false) }
                }
                return
            }
            if (currentEpoch == generationEpoch) {
                _state.update {
                    it.copy(
                        isSynthesizing = false,
                        isPlaying = false,
                        errorMessage = err.message ?: "Errore durante la sintesi vocale Kokoro",
                    )
                }
            }
            return
        }

        if (currentEpoch != generationEpoch) return

        val mediaItem = buildMediaItem(
            book = book,
            chapterTitle = stateSnapshot.currentChapter?.title ?: book.title,
            sentence = sentence,
            wavFile = wavFile,
        )

        queueMutex.withLock {
            if (currentEpoch != generationEpoch) return
            queuedSentenceIndices = mutableListOf(sentenceIndex)
            controller.setMediaItem(mediaItem, seekPositionMs.coerceAtLeast(0L))
            applyPlaybackSpeed(controller, stateSnapshot.speechRate)
            controller.playWhenReady = autoPlay
            controller.prepare()
            if (autoPlay) {
                lastPausedAtEpochMs = null
                controller.play()
                startProgressTicker()
            }
        }

        _state.update {
            it.copy(
                isSynthesizing = false,
                isPlaying = autoPlay,
                currentPositionMs = seekPositionMs.coerceAtLeast(0L),
            )
        }

        persistCurrentProgress()
        launchSlidingWindowPrefetch(startSentenceIndex = sentenceIndex, epoch = currentEpoch)
    }

    private fun launchPcmStreamProducer(
        startSentenceIndex: Int,
        epoch: Long,
        channel: Channel<PcmChunkPacket>,
    ) {
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            try {
                val snapshot = _state.value
                val book = snapshot.book ?: return@launch
                val kokoroSpeed = kokoroSpeedBucket(snapshot.speechRate)

                for (nextIndex in (startSentenceIndex + 1) until snapshot.sentences.size) {
                    if (!isActive || epoch != generationEpoch) break
                    val nextSentence = snapshot.sentences[nextIndex]
                    val voice = resolveVoiceForSentence(
                        sentence = nextSentence,
                        narratorVoice = snapshot.activeVoice,
                        dualVoiceEnabled = snapshot.dualVoiceEnabled,
                    )

                    val pcmResult = runCatching {
                        synthesizeSentenceToPcm(
                            book = book,
                            chapterIndex = snapshot.currentChapterIndex,
                            sentence = nextSentence,
                            voice = voice,
                            kokoroSpeed = kokoroSpeed,
                            highPriority = false,
                        )
                    }.getOrNull() ?: continue

                    if (!isActive || epoch != generationEpoch) break
                    channel.send(
                        PcmChunkPacket(
                            sentenceIndex = nextIndex,
                            pcm16 = pcmResult.pcm16,
                            sampleRate = pcmResult.sampleRate,
                            durationMs = pcmResult.durationMs,
                        ),
                    )
                }
            } finally {
                channel.close()
            }
        }
    }

    private fun launchChapterOpenWarmupPrefetch(startSentenceIndex: Int, epoch: Long) {
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            val snapshot = _state.value
            val book = snapshot.book ?: return@launch
            val kokoroSpeed = kokoroSpeedBucket(snapshot.speechRate)

            for (offset in 0 until PREFETCH_WINDOW_SIZE) {
                if (!isActive || epoch != generationEpoch) return@launch
                val targetIndex = startSentenceIndex + offset
                val targetSentence = snapshot.sentences.getOrNull(targetIndex) ?: break
                val voice = resolveVoiceForSentence(
                    sentence = targetSentence,
                    narratorVoice = snapshot.activeVoice,
                    dualVoiceEnabled = snapshot.dualVoiceEnabled,
                )
                runCatching {
                    synthesizeSentenceIfNeeded(
                        book = book,
                        chapterIndex = snapshot.currentChapterIndex,
                        sentence = targetSentence,
                        voice = voice,
                        kokoroSpeed = kokoroSpeed,
                        persistent = false,
                    )
                }
            }
        }
    }

    private suspend fun synthesizeSentenceToPcm(
        book: BookEntity,
        chapterIndex: Int,
        sentence: ReaderSentence,
        voice: ItalianVoice,
        kokoroSpeed: Float,
        highPriority: Boolean = false,
    ): SynthesizedPcmResult {
        audioCache.getIfCached(
            bookId = book.id,
            chapterIndex = chapterIndex,
            sentenceIndex = sentence.index,
            voiceId = voice.id,
            kokoroSpeed = kokoroSpeed,
            pauseAfterMs = sentence.pauseAfterMs,
        )?.let { cachedWav ->
            val decoded = withContext(Dispatchers.IO) { WavEncoder.readPcm16FromWav(cachedWav) }
            if (decoded != null) {
                val (shorts, sampleRate) = decoded
                val durationMs = ((shorts.size.toLong() * 1000L) / sampleRate).coerceAtLeast(1L)
                return SynthesizedPcmResult(
                    pcm16 = shorts,
                    sampleRate = sampleRate,
                    durationMs = durationMs,
                )
            }
        }

        return synthesizer.synthesizeToPcm(
            text = sentence.text,
            voice = voice,
            speechRate = kokoroSpeed,
            trailingSilenceMs = sentence.pauseAfterMs,
            highPriority = highPriority,
        )
    }

    private fun launchSlidingWindowPrefetch(startSentenceIndex: Int, epoch: Long) {
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            val snapshot = _state.value
            val book = snapshot.book ?: return@launch
            val controller = ensureMediaController()
            val kokoroSpeed = kokoroSpeedBucket(snapshot.speechRate)

            for (offset in 1..PREFETCH_WINDOW_SIZE) {
                if (!isActive || epoch != generationEpoch) return@launch
                val nextIndex = startSentenceIndex + offset
                val nextSentence = snapshot.sentences.getOrNull(nextIndex) ?: break

                val alreadyQueued = queueMutex.withLock {
                    queuedSentenceIndices.contains(nextIndex)
                }
                if (alreadyQueued) continue

                val voice = resolveVoiceForSentence(
                    sentence = nextSentence,
                    narratorVoice = snapshot.activeVoice,
                    dualVoiceEnabled = snapshot.dualVoiceEnabled,
                )

                val wavFile = runCatching {
                    synthesizeSentenceIfNeeded(
                        book = book,
                        chapterIndex = snapshot.currentChapterIndex,
                        sentence = nextSentence,
                        voice = voice,
                        kokoroSpeed = kokoroSpeed,
                        persistent = false,
                    )
                }.getOrNull() ?: continue

                if (!isActive || epoch != generationEpoch) return@launch

                val mediaItem = buildMediaItem(
                    book = book,
                    chapterTitle = snapshot.currentChapter?.title ?: book.title,
                    sentence = nextSentence,
                    wavFile = wavFile,
                )

                queueMutex.withLock {
                    if (!queuedSentenceIndices.contains(nextIndex) && epoch == generationEpoch) {
                        queuedSentenceIndices.add(nextIndex)
                        controller.addMediaItem(mediaItem)
                    }
                }
            }
        }
    }

    private suspend fun synthesizeSentenceIfNeeded(
        book: BookEntity,
        chapterIndex: Int,
        sentence: ReaderSentence,
        voice: ItalianVoice,
        kokoroSpeed: Float,
        persistent: Boolean,
        highPriority: Boolean = false,
    ): File {
        audioCache.getIfCached(
            bookId = book.id,
            chapterIndex = chapterIndex,
            sentenceIndex = sentence.index,
            voiceId = voice.id,
            kokoroSpeed = kokoroSpeed,
            pauseAfterMs = sentence.pauseAfterMs,
        )?.let { return it }

        val targetFile = audioCache.fileFor(
            bookId = book.id,
            chapterIndex = chapterIndex,
            sentenceIndex = sentence.index,
            voiceId = voice.id,
            kokoroSpeed = kokoroSpeed,
            pauseAfterMs = sentence.pauseAfterMs,
            persistent = persistent,
        )

        synthesizer.synthesizeToWav(
            text = sentence.text,
            voice = voice,
            speechRate = kokoroSpeed,
            trailingSilenceMs = sentence.pauseAfterMs,
            outputFile = targetFile,
            highPriority = highPriority,
        )
        if (!persistent) {
            audioCache.trimToBudget()
        }
        return targetFile
    }

    private fun resolveVoiceForSentence(
        sentence: ReaderSentence,
        narratorVoice: ItalianVoice,
        dualVoiceEnabled: Boolean,
    ): ItalianVoice =
        if (dualVoiceEnabled && sentence.isDialogue) narratorVoice.opposite() else narratorVoice

    private fun kokoroSpeedBucket(userRate: Float): Float =
        when {
            userRate < 0.92f -> 0.85f
            userRate <= 1.12f -> 1.0f
            else -> 1.25f
        }

    private fun playbackSpeedRatio(userRate: Float): Float {
        val kokoroSpeed = kokoroSpeedBucket(userRate)
        return (userRate / kokoroSpeed).coerceIn(0.6f, 2.0f)
    }

    private fun applyPlaybackSpeed(controller: MediaController, userRate: Float) {
        controller.playbackParameters = PlaybackParameters(playbackSpeedRatio(userRate), 1.0f)
    }

    private fun buildMediaItem(
        book: BookEntity,
        chapterTitle: String,
        sentence: ReaderSentence,
        wavFile: File,
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(chapterTitle)
            .setArtist(book.title)
            .setAlbumTitle(book.author)
            .setSubtitle(sentence.displayText.take(120))
            .build()

        return MediaItem.Builder()
            .setMediaId(sentence.index.toString())
            .setUri(Uri.fromFile(wavFile))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun seekRelativeMs(deltaMs: Long) {
        activeNavigationJob?.cancel()
        activeNavigationJob = scope.launch {
            if (_state.value.pcmStreamingEnabled) {
                val currentPos = if (pcmStreamPlayer.hasActiveStream) {
                    pcmStreamPlayer.currentPositionMs().coerceAtLeast(0L)
                } else {
                    _state.value.currentPositionMs.coerceAtLeast(0L)
                }
                val currentDur = if (pcmStreamPlayer.hasActiveStream) {
                    pcmStreamPlayer.currentDurationMs().coerceAtLeast(0L)
                } else {
                    _state.value.currentDurationMs.coerceAtLeast(0L)
                }
                val targetPos = currentPos + deltaMs
                when {
                    targetPos < 0L -> {
                        val prevIdx = _state.value.currentSentenceIndex - 1
                        if (prevIdx >= 0) {
                            prepareAndStartSentence(prevIdx, seekPositionMs = 0L, autoPlay = _state.value.isPlaying)
                        } else {
                            prepareAndStartSentence(0, seekPositionMs = 0L, autoPlay = _state.value.isPlaying)
                        }
                    }
                    currentDur > 0L && targetPos >= currentDur -> {
                        val nextIdx = _state.value.currentSentenceIndex + 1
                        if (nextIdx < _state.value.sentences.size) {
                            prepareAndStartSentence(nextIdx, seekPositionMs = 0L, autoPlay = _state.value.isPlaying)
                        } else {
                            prepareAndStartSentence(
                                _state.value.currentSentenceIndex,
                                seekPositionMs = (currentDur - 200L).coerceAtLeast(0L),
                                autoPlay = _state.value.isPlaying,
                            )
                        }
                    }
                    else -> {
                        prepareAndStartSentence(
                            _state.value.currentSentenceIndex,
                            seekPositionMs = targetPos,
                            autoPlay = _state.value.isPlaying,
                        )
                    }
                }
                return@launch
            }

            val controller = ensureMediaController()
            if (controller.mediaItemCount == 0) {
                prepareAndStartSentence(
                    _state.value.currentSentenceIndex,
                    seekPositionMs = 0L,
                    autoPlay = _state.value.isPlaying,
                )
                return@launch
            }
            val currentPos = controller.currentPosition.coerceAtLeast(0L)
            val currentDur = controller.duration.takeIf { it > 0L } ?: 0L
            val targetPos = currentPos + deltaMs

            when {
                targetPos < 0L -> {
                    val prevIdx = _state.value.currentSentenceIndex - 1
                    if (prevIdx >= 0) {
                        prepareAndStartSentence(prevIdx, seekPositionMs = 0L, autoPlay = _state.value.isPlaying)
                    } else {
                        controller.seekTo(0L)
                    }
                }
                currentDur > 0L && targetPos >= currentDur -> {
                    val nextIdx = _state.value.currentSentenceIndex + 1
                    if (nextIdx < _state.value.sentences.size) {
                        prepareAndStartSentence(nextIdx, seekPositionMs = 0L, autoPlay = _state.value.isPlaying)
                    } else {
                        controller.seekTo(currentDur)
                    }
                }
                else -> {
                    controller.seekTo(targetPos)
                    _state.update { it.copy(currentPositionMs = targetPos) }
                }
            }
        }
    }

    private suspend fun ensureMediaController(): MediaController {
        mediaController?.let { return it }
        controllerDeferred?.let { return it.await() }

        val deferred = CompletableDeferred<MediaController>()
        controllerDeferred = deferred

        val sessionToken = SessionToken(
            context,
            ComponentName(context, AudiobookPlaybackService::class.java),
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener(
            {
                runCatching { future.get() }.fold(
                    onSuccess = { controller ->
                        attachPlayerListener(controller)
                        mediaController = controller
                        deferred.complete(controller)
                    },
                    onFailure = { error ->
                        controllerDeferred = null
                        deferred.completeExceptionally(error)
                    },
                )
            },
            ContextCompat.getMainExecutor(context),
        )
        return deferred.await()
    }

    private fun attachPlayerListener(controller: MediaController) {
        controller.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    val current = _state.value
                    val isBufferingForAutoPlay = !isPlaying &&
                        (current.isSynthesizing || (controller.playWhenReady && controller.playbackState == Player.STATE_BUFFERING))
                    if (isBufferingForAutoPlay) return

                    _state.update { it.copy(isPlaying = isPlaying) }
                    if (!isPlaying) {
                        scope.launch { persistCurrentProgress() }
                    } else {
                        startProgressTicker()
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val newIndex = mediaItem?.mediaId?.toIntOrNull() ?: return
                    val current = _state.value
                    if (newIndex != current.currentSentenceIndex && !current.isSynthesizing) {
                        _state.update {
                            it.copy(
                                currentSentenceIndex = newIndex,
                                currentPositionMs = 0L,
                                currentDurationMs = controller.duration.coerceAtLeast(0L),
                            )
                        }
                        launchSlidingWindowPrefetch(newIndex, generationEpoch)
                        scope.launch { persistCurrentProgress() }
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        _state.update {
                            it.copy(currentDurationMs = controller.duration.coerceAtLeast(0L))
                        }
                    } else if (playbackState == Player.STATE_ENDED &&
                        !_state.value.isSynthesizing &&
                        queuedSentenceIndices.isNotEmpty()
                    ) {
                        handleChapterEnded()
                    }
                }
            },
        )
    }

    private fun handlePcmStreamEnded() {
        val current = _state.value
        if (current.sleepTimerOption == SleepTimerOption.END_OF_CHAPTER) {
            pcmStreamPlayer.stop()
            _state.update {
                it.copy(
                    isPlaying = false,
                    sleepTimerOption = SleepTimerOption.OFF,
                    sleepTimerRemainingMs = null,
                )
            }
            scope.launch { persistCurrentProgress() }
            return
        }

        val nextChapterIdx = current.currentChapterIndex + 1
        if (nextChapterIdx < current.flatChapters.size) {
            selectChapter(nextChapterIdx, autoPlay = true)
        } else {
            pcmStreamPlayer.stop()
            _state.update { it.copy(isPlaying = false) }
            scope.launch { persistCurrentProgress() }
        }
    }

    private fun handleChapterEnded() {
        val current = _state.value
        val lastQueued = queuedSentenceIndices.lastOrNull() ?: current.currentSentenceIndex
        if (lastQueued + 1 < current.sentences.size) {
            scope.launch {
                prepareAndStartSentence(lastQueued + 1, seekPositionMs = 0L, autoPlay = true)
            }
            return
        }

        if (current.sleepTimerOption == SleepTimerOption.END_OF_CHAPTER) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    sleepTimerOption = SleepTimerOption.OFF,
                    sleepTimerRemainingMs = null,
                )
            }
            scope.launch { persistCurrentProgress() }
            return
        }

        val nextChapterIdx = current.currentChapterIndex + 1
        if (nextChapterIdx < current.flatChapters.size) {
            selectChapter(nextChapterIdx, autoPlay = true)
        } else {
            _state.update { it.copy(isPlaying = false) }
            scope.launch { persistCurrentProgress() }
        }
    }

    private fun startProgressTicker() {
        progressTickJob?.cancel()
        progressTickJob = scope.launch {
            var elapsedSincePersistMs = 0L
            while (isActive) {
                delay(500L)
                val controller = mediaController ?: continue
                if (controller.isPlaying) {
                    _state.update {
                        it.copy(
                            currentPositionMs = controller.currentPosition.coerceAtLeast(0L),
                            currentDurationMs = controller.duration.coerceAtLeast(0L),
                        )
                    }
                    elapsedSincePersistMs += 500L
                    if (elapsedSincePersistMs >= AUTO_SAVE_INTERVAL_MS) {
                        elapsedSincePersistMs = 0L
                        persistCurrentProgress()
                    }
                }
            }
        }
    }

    private suspend fun persistCurrentProgress() {
        val current = _state.value
        val book = current.book ?: return
        val chapter = current.currentChapter ?: return
        val sentence = current.currentSentence

        val entity = ReadingProgressEntity(
            bookId = book.id,
            locatorJson = sentence?.locatorJson ?: "{}",
            chapterHref = chapter.href,
            chapterTitle = chapter.title,
            sentenceIndex = current.currentSentenceIndex,
            audioPositionMs = current.currentPositionMs,
            totalProgression = current.totalProgression,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        withContext(Dispatchers.IO) {
            readingProgressDao.upsert(entity)
        }
    }

    companion object {
        const val PREFETCH_WINDOW_SIZE = 8
        const val AUTO_SAVE_INTERVAL_MS = 5_000L
        const val SMART_REWIND_THRESHOLD_MS = 5 * 60_000L
        const val SMART_REWIND_MS = 2_000L
    }
}
