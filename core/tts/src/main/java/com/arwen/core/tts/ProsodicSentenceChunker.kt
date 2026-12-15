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

/**
 * Segmenta il testo normalizzato esclusivamente sui confini naturali di frase
 * (target 120–320 caratteri), senza mai spezzare sintagmi o parole a metà,
 * assegnando pause respiratorie dinamiche in base a punteggiatura e dialoghi.
 */
object ProsodicSentenceChunker {

    const val MIN_CHUNK_CHARS = 120
    const val MAX_CHUNK_CHARS = 320
    const val HARD_SENTENCE_SPLIT_CHARS = 420

    const val PAUSE_CLAUSE_MS = 220L
    const val PAUSE_SENTENCE_MS = 350L
    const val PAUSE_EXCLAMATION_QUESTION_MS = 480L
    const val PAUSE_DIALOGUE_TURN_MS = 500L
    const val PAUSE_ELLIPSIS_MS = 650L
    const val PAUSE_PARAGRAPH_MS = 700L
    const val PAUSE_CHAPTER_TITLE_MS = 1200L

    private val SENTENCE_SPLIT_REGEX = Regex("""(?<=[.!?…])\s+""")
    private val CLAUSE_SPLIT_REGEX = Regex("""(?<=[;:])\s+|(?<=,)\s+(?=[a-zàèéìòùA-ZÀÈÉÌÒÙ])""")

    fun chunk(blocks: List<ProsodicTextBlock>): List<SpeechChunk> {
        val result = mutableListOf<SpeechChunk>()
        var globalIndex = 0

        blocks.forEachIndexed { blockIdx, block ->
            val trimmedBlock = block.text.trim()
            if (trimmedBlock.isEmpty()) return@forEachIndexed

            if (block.isHeading) {
                result += SpeechChunk(
                    index = globalIndex++,
                    text = ensureTerminalPunctuation(trimmedBlock),
                    pauseAfterMs = PAUSE_CHAPTER_TITLE_MS,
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
                val sentences = splitIntoNaturalSentences(paragraph)
                val grouped = groupSentencesIntoProsodicChunks(sentences)
                grouped.forEachIndexed { chunkIdxInParagraph, chunkText ->
                    val isEndOfParagraph = chunkIdxInParagraph == grouped.lastIndex
                    val pauseMs = computeDynamicPause(
                        chunkText = chunkText,
                        isEndOfParagraph = isEndOfParagraph,
                        isDialogue = block.isDialogue,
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
    ): Long {
        val trimmed = chunkText.trimEnd()
        if (trimmed.endsWith("...") || trimmed.endsWith("…")) {
            return if (isEndOfParagraph) maxOf(PAUSE_PARAGRAPH_MS, PAUSE_ELLIPSIS_MS) else PAUSE_ELLIPSIS_MS
        }
        if (isEndOfParagraph) {
            return PAUSE_PARAGRAPH_MS
        }
        if (isDialogue) {
            return PAUSE_DIALOGUE_TURN_MS
        }
        return when (trimmed.lastOrNull()) {
            '?', '!' -> PAUSE_EXCLAMATION_QUESTION_MS
            ',', ';', ':' -> PAUSE_CLAUSE_MS
            else -> PAUSE_SENTENCE_MS
        }
    }

    private fun splitIntoNaturalSentences(paragraph: String): List<String> {
        val rawSentences = SENTENCE_SPLIT_REGEX.split(paragraph)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val finalSentences = mutableListOf<String>()
        for (sentence in rawSentences) {
            if (sentence.length <= HARD_SENTENCE_SPLIT_CHARS) {
                finalSentences += sentence
            } else {
                finalSentences += splitLongSentenceAtClauseBoundary(sentence)
            }
        }
        return finalSentences
    }

    private fun splitLongSentenceAtClauseBoundary(sentence: String): List<String> {
        val clauses = CLAUSE_SPLIT_REGEX.split(sentence)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (clauses.size <= 1) return listOf(sentence)

        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (clause in clauses) {
            if (current.isEmpty()) {
                current.append(clause)
            } else if (current.length + 1 + clause.length <= MAX_CHUNK_CHARS) {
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

    private fun groupSentencesIntoProsodicChunks(sentences: List<String>): List<String> {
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
                current.length >= MIN_CHUNK_CHARS && candidateLength > MAX_CHUNK_CHARS

            if (shouldFlushBeforeAdding || candidateLength > MAX_CHUNK_CHARS) {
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
