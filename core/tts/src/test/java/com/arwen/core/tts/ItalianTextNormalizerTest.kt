package com.arwen.core.tts

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ItalianTextNormalizerTest {

    @Test
    fun `expands roman numerals in chapter and part headings`() {
        val result = ItalianTextNormalizer.normalize("Cap. IV - Parte II: Il ritorno")
        assertThat(result).contains("Capitolo quarto")
        assertThat(result).contains("Parte seconda")
    }

    @Test
    fun `expands page numbers and common Italian abbreviations`() {
        val result = ItalianTextNormalizer.normalize("Vedi pag. 24, es. note del prof. Rossi, ecc.")
        assertThat(result).isEqualTo("Vedi pagina ventiquattro, esempio note del professor Rossi, eccetera")
    }

    @Test
    fun `removes URLs, footnote markers, and isolated page numbers`() {
        val raw = """
            12
            Questo concetto è spiegato bene[1] nel testo* principale.
            Visita https://example.com/note per dettagli.
            - 13 -
        """.trimIndent()

        val result = ItalianTextNormalizer.normalize(raw)
        assertThat(result).doesNotContain("12")
        assertThat(result).doesNotContain("13")
        assertThat(result).doesNotContain("[1]")
        assertThat(result).doesNotContain("https://")
        assertThat(result).contains("Questo concetto è spiegato bene nel testo principale.")
    }

    @Test
    fun `normalizes Italian dialogue guillemets and em dashes smoothly`() {
        val raw = """
            — Buongiorno! — disse Lucia.
            «Come stai oggi?» rispose Renzo.
        """.trimIndent()

        val result = ItalianTextNormalizer.normalize(raw)
        assertThat(result).doesNotContain("«")
        assertThat(result).doesNotContain("»")
        assertThat(result).doesNotContain("—")
        assertThat(result).contains("Buongiorno!")
        assertThat(result).contains("Come stai oggi?")
    }

    @Test
    fun `detects and removes repeated PDF running headers`() {
        val pages = listOf(
            "I Promessi Sposi\nPrima pagina del romanzo.",
            "I Promessi Sposi\nSeconda pagina del romanzo.",
            "I Promessi Sposi\nTerza pagina del romanzo.",
            "I Promessi Sposi\nQuarta pagina del romanzo.",
        )
        val headers = ItalianTextNormalizer.detectRepeatedHeaders(pages)
        assertThat(headers).contains("I Promessi Sposi")

        val normalized = ItalianTextNormalizer.normalize(pages[1], repeatedHeaders = headers)
        assertThat(normalized).isEqualTo("Seconda pagina del romanzo.")
    }

    @Test
    fun `extracts dialogue segments separately from narration for dual voice mode`() {
        val raw = "Renzo guardò il lago. «Partiremo domani mattina» disse sottovoce."
        val segments = ItalianTextNormalizer.extractDialogueAwareSegments(raw)

        assertThat(segments).hasSize(3)
        assertThat(segments[0].isDialogue).isFalse()
        assertThat(segments[0].text).contains("Renzo guardò il lago.")
        assertThat(segments[1].isDialogue).isTrue()
        assertThat(segments[1].text).contains("Partiremo domani mattina")
        assertThat(segments[2].isDialogue).isFalse()
        assertThat(segments[2].text).contains("disse sottovoce.")
    }
}
