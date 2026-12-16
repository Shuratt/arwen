package com.arwen.core.tts

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProsodicSentenceChunkerTest {

    @Test
    fun `assigns chapter title pause after chapter heading`() {
        val chunks = ProsodicSentenceChunker.chunk(
            listOf(
                ProsodicTextBlock(text = "Capitolo primo", isHeading = true),
                ProsodicTextBlock(text = "Quel ramo del lago di Como, che volge a mezzogiorno, tra due catene non interrotte di monti, tutto a seni e a golfi, si vien quasi a un tratto a restringere.", isHeading = false),
            ),
        )

        assertThat(chunks).hasSize(2)
        assertThat(chunks[0].isHeading).isTrue()
        assertThat(chunks[0].text).isEqualTo("Capitolo primo.")
        assertThat(chunks[0].pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_CHAPTER_TITLE_MS)
        assertThat(chunks[1].pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_PARAGRAPH_MS)
    }

    @Test
    fun `groups short sentences within 120-320 char window without breaking words`() {
        val s1 = "Il sole sorgeva dietro le montagne."
        val s2 = "L'aria del mattino era fresca e limpida sopra la valle silenziosa."
        val s3 = "Un piccolo sentiero conduceva fino alla riva del fiume azzurro dove sostavano le barche."
        val s4 = "I pescatori preparavano le reti prima della partenza verso il mare aperto."
        val s5 = "Qualche gabbiano volava alto nel cielo terso annunciando una giornata serena e ventosa."

        val chunks = ProsodicSentenceChunker.chunk(
            listOf(ProsodicTextBlock(text = "$s1 $s2 $s3 $s4 $s5", isHeading = false)),
        )

        assertThat(chunks.size).isGreaterThan(1)
        for (chunk in chunks) {
            assertThat(chunk.text.length).isAtMost(ProsodicSentenceChunker.MAX_CHUNK_CHARS)
            assertThat(chunk.text.last()).isIn(listOf('.', '!', '?', '…'))
        }
        // Solo l'ultimo chunk del paragrafo riceve PAUSE_PARAGRAPH_MS; i precedenti ricevono PAUSE_SENTENCE_MS
        assertThat(chunks.first().pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_SENTENCE_MS)
        assertThat(chunks.last().pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_PARAGRAPH_MS)
    }

    @Test
    fun `applies custom pause config when provided`() {
        val custom = ProsodicPauseConfig(
            sentenceMs = 90L,
            paragraphMs = 150L,
            chapterTitleMs = 450L,
        )
        val chunks = ProsodicSentenceChunker.chunk(
            blocks = listOf(
                ProsodicTextBlock(text = "Capitolo due", isHeading = true),
                ProsodicTextBlock(text = "Una frase di prova molto breve ma completa.", isHeading = false),
            ),
            pauseConfig = custom,
        )

        assertThat(chunks).hasSize(2)
        assertThat(chunks[0].pauseAfterMs).isEqualTo(450L)
        assertThat(chunks[1].pauseAfterMs).isEqualTo(150L)
    }

    @Test
    fun `assigns longer dynamic pauses for questions and ellipsis`() {
        val longQuestion = "Ma davvero pensi che riusciremo a raggiungere il rifugio alpino lassù in vetta prima che scenda la notte fonda e gelida sulle nostre cime innevate, solitarie e silenziose del nord?"
        val secondSentence = "Forse dovremmo affrettare il passo senza perderci d'animo lungo tutto questo sentiero ripido, stretto, pietroso e tortuoso prima che arrivi la nebbia fitta dal fondovalle..."
        val thirdSentence = "Andiamo subito avanti senza esitare un solo istante prima che faccia buio pesto e il vento gelido spazzi via per sempre le ultime tracce lungo la cresta."

        val chunks = ProsodicSentenceChunker.chunk(
            listOf(ProsodicTextBlock(text = "$longQuestion $secondSentence $thirdSentence", isHeading = false)),
        )

        assertThat(chunks).hasSize(3)
        assertThat(chunks[0].pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_EXCLAMATION_QUESTION_MS)
        assertThat(chunks[1].pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_ELLIPSIS_MS)
        assertThat(chunks[2].pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_PARAGRAPH_MS)
    }

    @Test
    fun `merges short sentences into larger blocks when preferLargerChunks is enabled`() {
        val sentences = listOf(
            "Il sole sorgeva dietro le montagne.",
            "L'aria del mattino era fresca e limpida sopra la valle.",
            "Un piccolo sentiero conduceva fino alla riva del fiume azzurro.",
            "I pescatori preparavano le reti prima della partenza.",
            "Qualche gabbiano volava alto nel cielo terso annunciando il vento.",
            "Le onde leggere lambivano le chiglie di legno delle barche ormeggiate.",
        ).joinToString(" ")

        val standardChunks = ProsodicSentenceChunker.chunk(
            blocks = listOf(ProsodicTextBlock(text = sentences, isHeading = false)),
            preferLargerChunks = false,
        )
        val widerChunks = ProsodicSentenceChunker.chunk(
            blocks = listOf(ProsodicTextBlock(text = sentences, isHeading = false)),
            preferLargerChunks = true,
        )

        assertThat(widerChunks.size).isLessThan(standardChunks.size)
        for (chunk in widerChunks) {
            assertThat(chunk.text.length).isAtMost(ProsodicSentenceChunker.WIDE_MAX_CHUNK_CHARS)
        }
    }
}
