package com.arwen.core.tts

import java.util.Locale

data class NormalizedSegment(
    val text: String,
    val isDialogue: Boolean,
)

/**
 * Normalizzatore linguistico per testi letterari italiani (EPUB/PDF) destinati a sintesi vocale Kokoro.
 *
 * Operazioni principali:
 * - Rimozione di URL, richiami di nota (`[1]`, `*`), numeri di pagina isolati e intestazioni ripetute.
 * - Estrazione consapevole dei dialoghi italiani (`«...»`, `“...”`, `— ...`) per supporto doppia voce.
 * - Normalizzazione di virgolette e trattini di dialogo italiani per evitare letture metalliche.
 * - Espansione di abbreviazioni comuni (`Cap.`, `pag.`, `ecc.`, `dott.`, `prof.`, ecc.).
 * - Conversione di numeri romani in titoli (`Cap. IV` -> `Capitolo quarto`) e numeri cardinali editoriali.
 */
object ItalianTextNormalizer {

    private val URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)\S+""")
    private val FOOTNOTE_BRACKET_REGEX = Regex("""\[\s*(?:\d+|[*†‡§]+)\s*]""")
    private val FOOTNOTE_ASTERISK_SUFFIX_REGEX = Regex("""([\p{L}\p{N}.,;:!?»”])[*†‡]+(?=\s|$)""")
    private val ISOLATED_PAGE_LINE_REGEX = Regex("""^\s*[-–—]?\s*(?:pag\.?|p\.|pagina)?\s*\d{1,5}\s*[-–—]?\s*$""", RegexOption.IGNORE_CASE)
    private val MULTIPLE_SPACES_REGEX = Regex("""[ \t\u00A0]+""")
    private val MULTIPLE_NEWLINES_REGEX = Regex("""\n{3,}""")

    // Dialoghi italiani: caporali «...», virgolette curve “...”, o battuta aperta con lineetta — ...
    private val DIALOGUE_SPAN_REGEX = Regex("""«[^»]+»|“[^”]+”|(?m)^\s*[—–]\s+[^—–\n]+(?=\s+[—–]|$)""")

    private val ROMAN_HEADING_REGEX = Regex(
        """\b(Cap\.?|Capitolo|Parte|Sezione|Sez\.?|Libro|Atto|Scena|Canto|Tomo|Vol\.?|Volume)\s+([IVXLCDM]+)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val PAGE_NUMBER_REGEX = Regex(
        """\b(pag\.?|pagg\.?|pagina|pagine)\s+(\d{1,4})\b""",
        RegexOption.IGNORE_CASE,
    )

    private val ABBREVIATIONS: List<Pair<Regex, String>> = listOf(
        Regex("""\bCap\.""", RegexOption.IGNORE_CASE) to "Capitolo",
        Regex("""\bSez\.""", RegexOption.IGNORE_CASE) to "Sezione",
        Regex("""\bpagg\.""", RegexOption.IGNORE_CASE) to "pagine",
        Regex("""\bpag\.""", RegexOption.IGNORE_CASE) to "pagina",
        Regex("""\becc\.""", RegexOption.IGNORE_CASE) to "eccetera",
        Regex("""\bes\.""", RegexOption.IGNORE_CASE) to "esempio",
        Regex("""\bprof\.""", RegexOption.IGNORE_CASE) to "professor",
        Regex("""\bdott\.""", RegexOption.IGNORE_CASE) to "dottor",
        Regex("""\bing\.""", RegexOption.IGNORE_CASE) to "ingegner",
        Regex("""\bavv\.""", RegexOption.IGNORE_CASE) to "avvocato",
        Regex("""\bsigg\.""", RegexOption.IGNORE_CASE) to "signori",
        Regex("""\bsig\.ra\b""", RegexOption.IGNORE_CASE) to "signora",
        Regex("""\bsig\.""", RegexOption.IGNORE_CASE) to "signor",
        Regex("""\bnr\.""", RegexOption.IGNORE_CASE) to "numero",
        Regex("""\bvol\.""", RegexOption.IGNORE_CASE) to "volume",
        Regex("""\bfig\.""", RegexOption.IGNORE_CASE) to "figura",
        Regex("""\bcfr\.""", RegexOption.IGNORE_CASE) to "confronta",
        Regex("""\bart\.""", RegexOption.IGNORE_CASE) to "articolo",
        Regex("""\bpar\.""", RegexOption.IGNORE_CASE) to "paragrafo",
        Regex("""\bop\.\s*cit\.""", RegexOption.IGNORE_CASE) to "opera citata",
    )

    private val FEMININE_HEADING_PREFIXES = setOf(
        "parte",
        "sezione",
        "sez.",
        "sez",
        "scena",
    )

    fun normalize(
        rawText: String,
        repeatedHeaders: Set<String> = emptySet(),
    ): String {
        val preCleaned = preCleanLines(rawText, repeatedHeaders)
        if (preCleaned.isBlank()) return ""
        return normalizeFragment(preCleaned)
    }

    /**
     * Divide il testo in segmenti normalizzati preservando l'informazione `isDialogue`
     * (utile per pause prosodiche dedicate e per la modalità doppia voce narratore/dialoghi).
     */
    fun extractDialogueAwareSegments(
        rawText: String,
        repeatedHeaders: Set<String> = emptySet(),
    ): List<NormalizedSegment> {
        val preCleaned = preCleanLines(rawText, repeatedHeaders)
        if (preCleaned.isBlank()) return emptyList()

        val matches = DIALOGUE_SPAN_REGEX.findAll(preCleaned).toList()
        if (matches.isEmpty()) {
            val normalized = normalizeFragment(preCleaned)
            return if (normalized.isEmpty()) emptyList() else listOf(NormalizedSegment(normalized, isDialogue = false))
        }

        val segments = mutableListOf<NormalizedSegment>()
        var cursor = 0
        for (match in matches) {
            if (match.range.first > cursor) {
                val narrationRaw = preCleaned.substring(cursor, match.range.first)
                val narrationNorm = normalizeFragment(narrationRaw)
                if (narrationNorm.isNotEmpty()) {
                    segments += NormalizedSegment(narrationNorm, isDialogue = false)
                }
            }
            val dialogueNorm = normalizeFragment(match.value)
            if (dialogueNorm.isNotEmpty()) {
                segments += NormalizedSegment(dialogueNorm, isDialogue = true)
            }
            cursor = match.range.last + 1
        }
        if (cursor < preCleaned.length) {
            val tailNorm = normalizeFragment(preCleaned.substring(cursor))
            if (tailNorm.isNotEmpty()) {
                segments += NormalizedSegment(tailNorm, isDialogue = false)
            }
        }
        return segments
    }

    private fun preCleanLines(
        rawText: String,
        repeatedHeaders: Set<String>,
    ): String {
        if (rawText.isBlank()) return ""
        val normalizedRepeated = repeatedHeaders
            .map { it.trim().lowercase(Locale.ITALIAN) }
            .filter { it.isNotEmpty() }
            .toSet()

        val cleanedLines = rawText
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .mapNotNull { line ->
                val trimmed = line.trim()
                when {
                    trimmed.isEmpty() -> ""
                    ISOLATED_PAGE_LINE_REGEX.matches(trimmed) -> null
                    normalizedRepeated.contains(trimmed.lowercase(Locale.ITALIAN)) -> null
                    else -> trimmed
                }
            }

        var text = cleanedLines.joinToString("\n")
        text = MULTIPLE_NEWLINES_REGEX.replace(text, "\n\n")
        text = URL_REGEX.replace(text, "")
        text = FOOTNOTE_BRACKET_REGEX.replace(text, "")
        text = FOOTNOTE_ASTERISK_SUFFIX_REGEX.replace(text, "$1")
        return text
    }

    private fun normalizeFragment(fragment: String): String {
        var text = normalizeItalianDialogues(fragment)
        text = expandRomanHeadings(text)
        text = expandPageNumbers(text)

        for ((pattern, replacement) in ABBREVIATIONS) {
            text = pattern.replace(text, replacement)
        }

        text = text.lines().joinToString("\n") { line ->
            MULTIPLE_SPACES_REGEX.replace(line, " ").trim()
        }
        return MULTIPLE_NEWLINES_REGEX.replace(text, "\n\n").trim()
    }

    fun detectRepeatedHeaders(pages: List<String>): Set<String> {
        if (pages.size < 3) return emptySet()
        val lineCounts = mutableMapOf<String, Int>()
        for (page in pages) {
            val candidateLines = page.lines()
                .map { it.trim() }
                .filter { it.length in 3..80 }
            val topAndBottom = (candidateLines.take(2) + candidateLines.takeLast(2)).distinct()
            for (line in topAndBottom) {
                if (!ISOLATED_PAGE_LINE_REGEX.matches(line)) {
                    lineCounts[line] = (lineCounts[line] ?: 0) + 1
                }
            }
        }
        val threshold = (pages.size / 2).coerceAtLeast(3)
        return lineCounts.filterValues { it >= threshold }.keys
    }

    private fun normalizeItalianDialogues(input: String): String {
        var out = input
        out = out.replace("«", ", ").replace("»", ", ")
        out = out.replace("“", "\"").replace("”", "\"")
        out = out.replace("‘", "'").replace("’", "'")
        out = out.replace(Regex("""(?m)^\s*[—–-]\s+"""), "")
        out = out.replace(Regex("""\s+[—–]\s+"""), ", ")
        out = out.replace("—", ", ")
        out = out.replace(Regex("""([.!?])\s*,"""), "$1")
        out = out.replace(Regex("""^,\s*"""), "")
        out = out.replace(Regex("""\n,\s*"""), "\n")
        out = out.replace(Regex("""\s+([,.;:!?])"""), "$1")
        out = out.replace(Regex(""",{2,}"""), ",")
        return out
    }

    private fun expandRomanHeadings(input: String): String =
        ROMAN_HEADING_REGEX.replace(input) { match ->
            val rawLabel = match.groupValues[1]
            val roman = match.groupValues[2].uppercase(Locale.ROOT)
            val number = romanToInt(roman) ?: return@replace match.value
            val expandedLabel = expandHeadingLabel(rawLabel)
            val isFeminine = rawLabel.lowercase(Locale.ITALIAN).trimEnd('.') in FEMININE_HEADING_PREFIXES
            val ordinal = intToItalianOrdinal(number, feminine = isFeminine)
                ?: intToItalianCardinal(number)
            "$expandedLabel $ordinal"
        }

    private fun expandPageNumbers(input: String): String =
        PAGE_NUMBER_REGEX.replace(input) { match ->
            val rawLabel = match.groupValues[1].lowercase(Locale.ITALIAN).trimEnd('.')
            val number = match.groupValues[2].toIntOrNull() ?: return@replace match.value
            val expandedLabel = if (rawLabel == "pagg" || rawLabel == "pagine") "pagine" else "pagina"
            val spoken = intToItalianCardinal(number)
            "$expandedLabel $spoken"
        }

    private fun expandHeadingLabel(raw: String): String =
        when (raw.lowercase(Locale.ITALIAN).trimEnd('.')) {
            "cap", "capitolo" -> "Capitolo"
            "sez", "sezione" -> "Sezione"
            "vol", "volume" -> "Volume"
            "parte" -> "Parte"
            "libro" -> "Libro"
            "atto" -> "Atto"
            "scena" -> "Scena"
            "canto" -> "Canto"
            "tomo" -> "Tomo"
            else -> raw
        }

    fun romanToInt(roman: String): Int? {
        if (roman.isEmpty()) return null
        val values = mapOf(
            'I' to 1,
            'V' to 5,
            'X' to 10,
            'L' to 50,
            'C' to 100,
            'D' to 500,
            'M' to 1000,
        )
        var total = 0
        var prev = 0
        for (ch in roman.uppercase(Locale.ROOT).reversed()) {
            val value = values[ch] ?: return null
            if (value < prev) {
                total -= value
            } else {
                total += value
                prev = value
            }
        }
        return if (total in 1..3999) total else null
    }

    fun intToItalianOrdinal(number: Int, feminine: Boolean = false): String? {
        val base = when (number) {
            1 -> "prim"
            2 -> "second"
            3 -> "terz"
            4 -> "quart"
            5 -> "quint"
            6 -> "sest"
            7 -> "settim"
            8 -> "ottav"
            9 -> "non"
            10 -> "decim"
            11 -> "undicesim"
            12 -> "dodicesim"
            13 -> "tredicesim"
            14 -> "quattordicesim"
            15 -> "quindicesim"
            16 -> "sedicesim"
            17 -> "diciassettesim"
            18 -> "diciottesim"
            19 -> "diciannovesim"
            20 -> "ventesim"
            in 21..99 -> {
                val stem = intToItalianCardinal(number)
                val trimmed = if (stem.endsWith("a") || stem.endsWith("e") || stem.endsWith("o") || stem.endsWith("i")) {
                    if (number % 10 == 3 || number % 10 == 6) stem else stem.dropLast(1)
                } else {
                    stem
                }
                "${trimmed}esim"
            }
            100 -> "centesim"
            else -> return null
        }
        return base + if (feminine) "a" else "o"
    }

    fun intToItalianCardinal(number: Int): String {
        if (number == 0) return "zero"
        if (number < 0 || number > 9999) return number.toString()

        val units = arrayOf("", "uno", "due", "tre", "quattro", "cinque", "sei", "sette", "otto", "nove")
        val teens = arrayOf(
            "dieci", "undici", "dodici", "tredici", "quattordici",
            "quindici", "sedici", "diciassette", "diciotto", "diciannove",
        )
        val tens = arrayOf("", "", "venti", "trenta", "quaranta", "cinquanta", "sessanta", "settanta", "ottanta", "novanta")

        val sb = StringBuilder()
        val thousands = number / 1000
        val remThousands = number % 1000
        if (thousands > 0) {
            if (thousands == 1) {
                sb.append("mille")
            } else {
                sb.append(units[thousands]).append("mila")
            }
        }

        val hundreds = remThousands / 100
        val remHundreds = remThousands % 100
        if (hundreds > 0) {
            if (hundreds > 1) {
                sb.append(units[hundreds])
            }
            sb.append("cento")
        }

        if (remHundreds in 1..9) {
            sb.append(units[remHundreds])
        } else if (remHundreds in 10..19) {
            sb.append(teens[remHundreds - 10])
        } else if (remHundreds >= 20) {
            val t = remHundreds / 10
            val u = remHundreds % 10
            val tenWord = if (u == 1 || u == 8) tens[t].dropLast(1) else tens[t]
            sb.append(tenWord)
            if (u > 0) {
                sb.append(units[u])
            }
        }
        return sb.toString()
    }
}
