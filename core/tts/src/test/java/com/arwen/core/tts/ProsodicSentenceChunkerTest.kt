package com.arwen.core.tts

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProsodicSentenceChunkerTest {

    @Test
    fun `assigns 1200ms pause after chapter heading`() {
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
        // Solo l'ultimo chunk del paragrafo riceve 700ms; i precedenti ricevono 350ms
        assertThat(chunks.first().pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_SENTENCE_MS)
        assertThat(chunks.last().pauseAfterMs).isEqualTo(ProsodicSentenceChunker.PAUSE_PARAGRAPH_MS)
    }
}
