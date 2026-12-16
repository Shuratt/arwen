package com.arwen.core.tts

data class ProsodicTextBlock(
    val text: String,
    val isHeading: Boolean = false,
    val isDialogue: Boolean = false,
)

data class SpeechChunk(
    val index: Int,
    val text: String,
    val pauseAfterMs: Long,
    val isHeading: Boolean,
    val isDialogue: Boolean,
    val sourceBlockIndex: Int,
)

data class ProsodicPauseConfig(
    val clauseMs: Long = ProsodicSentenceChunker.PAUSE_CLAUSE_MS,
    val sentenceMs: Long = ProsodicSentenceChunker.PAUSE_SENTENCE_MS,
    val exclamationQuestionMs: Long = ProsodicSentenceChunker.PAUSE_EXCLAMATION_QUESTION_MS,
    val dialogueTurnMs: Long = ProsodicSentenceChunker.PAUSE_DIALOGUE_TURN_MS,
    val ellipsisMs: Long = ProsodicSentenceChunker.PAUSE_ELLIPSIS_MS,
    val paragraphMs: Long = ProsodicSentenceChunker.PAUSE_PARAGRAPH_MS,
    val chapterTitleMs: Long = ProsodicSentenceChunker.PAUSE_CHAPTER_TITLE_MS,
)

/**
 * Segmenta il testo normalizzato esclusivamente sui confini naturali di frase
 * (target 120–320 caratteri), senza mai spezzare sintagmi o parole a metà,
 * assegnando pause respiratorie dinamiche in base a punteggiatura e dialoghi.
 */
object ProsodicSentenceChunker {

    const val MIN_CHUNK_CHARS = 120
    const val MAX_CHUNK_CHARS = 320
    const val HARD_SENTENCE_SPLIT_CHARS = 420

    const val WIDE_MIN_CHUNK_CHARS = 220
    const val WIDE_MAX_CHUNK_CHARS = 420
    const val WIDE_HARD_SENTENCE_SPLIT_CHARS = 460

    const val PAUSE_CLAUSE_MS = 120L
    const val PAUSE_SENTENCE_MS = 200L
    const val PAUSE_EXCLAMATION_QUESTION_MS = 280L
    const val PAUSE_DIALOGUE_TURN_MS = 300L
    const val PAUSE_ELLIPSIS_MS = 420L
    const val PAUSE_PARAGRAPH_MS = 300L
    const val PAUSE_CHAPTER_TITLE_MS = 700L

    private val SENTENCE_SPLIT_REGEX = Regex("""(?<=[.!?…])\s+""")
    private val CLAUSE_SPLIT_REGEX = Regex("""(?<=[;:])\s+|(?<=,)\s+(?=[a-zàèéìòùA-ZÀÈÉÌÒÙ])""")

    fun chunk(
        blocks: List<ProsodicTextBlock>,
        pauseConfig: ProsodicPauseConfig = ProsodicPauseConfig(),
        preferLargerChunks: Boolean = false,
    ): List<SpeechChunk> {
        val minChunkChars = if (preferLargerChunks) WIDE_MIN_CHUNK_CHARS else MIN_CHUNK_CHARS
        val maxChunkChars = if (preferLargerChunks) WIDE_MAX_CHUNK_CHARS else MAX_CHUNK_CHARS
        val hardSplitChars = if (preferLargerChunks) WIDE_HARD_SENTENCE_SPLIT_CHARS else HARD_SENTENCE_SPLIT_CHARS

        val result = mutableListOf<SpeechChunk>()
        var globalIndex = 0

        blocks.forEachIndexed { blockIdx, block ->
            val trimmedBlock = block.text.trim()
            if (trimmedBlock.isEmpty()) return@forEachIndexed

            if (block.isHeading) {
                result += SpeechChunk(
                    index = globalIndex++,
                    text = ensureTerminalPunctuation(trimmedBlock),
                    pauseAfterMs = pauseConfig.chapterTitleMs,
                    isHeading = true,
                    isDialogue = false,
                    sourceBlockIndex = blockIdx,
                )
                return@forEachIndexed
            }

            val paragraphs = trimmedBlock.split(Regex("""\n{2,}"""))
                .map { it.replace('\n', ' ').replace(Regex("""\s+"""), " ").trim() }
                .filter { it.isNotEmpty() }

            paragraphs.forEach { paragraph ->
                val sentences = splitIntoNaturalSentences(paragraph, hardSplitChars, maxChunkChars)
                val grouped = groupSentencesIntoProsodicChunks(sentences, minChunkChars, maxChunkChars)
                grouped.forEachIndexed { chunkIdxInParagraph, chunkText ->
                    val isEndOfParagraph = chunkIdxInParagraph == grouped.lastIndex
                    val pauseMs = computeDynamicPause(
                        chunkText = chunkText,
                        isEndOfParagraph = isEndOfParagraph,
                        isDialogue = block.isDialogue,
                        pauseConfig = pauseConfig,
                    )
                    result += SpeechChunk(
                        index = globalIndex++,
                        text = chunkText,
                        pauseAfterMs = pauseMs,
                        isHeading = false,
                        isDialogue = block.isDialogue,
                        sourceBlockIndex = blockIdx,
                    )
                }
            }
        }

        return result
    }

    private fun computeDynamicPause(
        chunkText: String,
        isEndOfParagraph: Boolean,
        isDialogue: Boolean,
        pauseConfig: ProsodicPauseConfig,
    ): Long {
        val trimmed = chunkText.trimEnd()
        if (trimmed.endsWith("...") || trimmed.endsWith("…")) {
            return if (isEndOfParagraph) maxOf(pauseConfig.paragraphMs, pauseConfig.ellipsisMs) else pauseConfig.ellipsisMs
        }
        if (isEndOfParagraph) {
            return pauseConfig.paragraphMs
        }
        if (isDialogue) {
            return pauseConfig.dialogueTurnMs
        }
        return when (trimmed.lastOrNull()) {
            '?', '!' -> pauseConfig.exclamationQuestionMs
            ',', ';', ':' -> pauseConfig.clauseMs
            else -> pauseConfig.sentenceMs
        }
    }

    private fun splitIntoNaturalSentences(
        paragraph: String,
        hardSplitChars: Int,
        maxChunkChars: Int,
    ): List<String> {
        val rawSentences = SENTENCE_SPLIT_REGEX.split(paragraph)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val finalSentences = mutableListOf<String>()
        for (sentence in rawSentences) {
            if (sentence.length <= hardSplitChars) {
                finalSentences += sentence
            } else {
                finalSentences += splitLongSentenceAtClauseBoundary(sentence, maxChunkChars)
            }
        }
        return finalSentences
    }

    private fun splitLongSentenceAtClauseBoundary(
        sentence: String,
        maxChunkChars: Int,
    ): List<String> {
        val clauses = CLAUSE_SPLIT_REGEX.split(sentence)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (clauses.size <= 1) return listOf(sentence)

        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (clause in clauses) {
            if (current.isEmpty()) {
                current.append(clause)
            } else if (current.length + 1 + clause.length <= maxChunkChars) {
                current.append(' ').append(clause)
            } else {
                chunks += current.toString()
                current.clear()
                current.append(clause)
            }
        }
        if (current.isNotEmpty()) {
            chunks += current.toString()
        }
        return chunks
    }

    private fun groupSentencesIntoProsodicChunks(
        sentences: List<String>,
        minChunkChars: Int,
        maxChunkChars: Int,
    ): List<String> {
        if (sentences.isEmpty()) return emptyList()
        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (current.isEmpty()) {
                current.append(sentence)
                continue
            }

            val candidateLength = current.length + 1 + sentence.length
            val shouldFlushBeforeAdding =
                current.length >= minChunkChars && candidateLength > maxChunkChars

            if (shouldFlushBeforeAdding || candidateLength > maxChunkChars) {
                chunks += current.toString()
                current.clear()
                current.append(sentence)
            } else {
                current.append(' ').append(sentence)
            }
        }

        if (current.isNotEmpty()) {
            chunks += current.toString()
        }
        return chunks
    }

    private fun ensureTerminalPunctuation(text: String): String {
        val last = text.lastOrNull() ?: return text
        return if (last in charArrayOf('.', '!', '?', '…', ':')) text else "$text."
    }
}
