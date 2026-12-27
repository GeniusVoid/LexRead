package com.example.reader

data class TappedWordContext(
    val cleanedWord: String,
    val normalizedWord: String,
    val sourceSentence: String,
    val startIndex: Int = 0,
    val endIndex: Int = 0
)

object WordContextExtractor {

    private val SENTENCE_TERMINATORS = charArrayOf('.', '!', '?', '\n')

    fun extractAtOffset(text: String, rawOffset: Int): TappedWordContext? {
        if (text.isBlank()) return null
        val safeOffset = rawOffset.coerceIn(0, text.lastIndex)

        // If user tapped on punctuation/whitespace adjacent to a word, nudge by 1 char.
        var anchor = safeOffset
        if (!isWordChar(text[anchor])) {
            anchor = when {
                anchor > 0 && isWordChar(text[anchor - 1]) -> anchor - 1
                anchor < text.lastIndex && isWordChar(text[anchor + 1]) -> anchor + 1
                else -> return null
            }
        }

        var start = anchor
        while (start > 0 && isWordChar(text[start - 1])) {
            start--
        }
        var end = anchor + 1
        while (end < text.length && isWordChar(text[end])) {
            end++
        }

        val rawWord = text.substring(start, end)
        val cleaned = cleanWord(rawWord)
        if (cleaned.length < 2 && cleaned.none { it.isLetter() }) return null

        val leadingTrim = rawWord.indexOfFirst { it.isLetterOrDigit() }.coerceAtLeast(0)
        val cleanStart = (start + leadingTrim).coerceIn(0, text.length)
        val cleanEnd = (cleanStart + cleaned.length).coerceIn(cleanStart, text.length)

        val sentence = extractSentence(text, start, end)
        return TappedWordContext(
            cleanedWord = cleaned,
            normalizedWord = cleaned.lowercase(),
            sourceSentence = sentence,
            startIndex = cleanStart,
            endIndex = cleanEnd
        )
    }

    /**
     * Expands a character offset to the enclosing word boundaries [start, end).
     */
    fun extractWordBounds(text: String, rawOffset: Int): IntRange? {
        if (text.isBlank()) return null
        val safeOffset = rawOffset.coerceIn(0, text.lastIndex)
        var anchor = safeOffset
        if (!isWordChar(text[anchor])) {
            anchor = when {
                anchor > 0 && isWordChar(text[anchor - 1]) -> anchor - 1
                anchor < text.lastIndex && isWordChar(text[anchor + 1]) -> anchor + 1
                else -> return null
            }
        }
        var start = anchor
        while (start > 0 && isWordChar(text[start - 1])) start--
        var end = anchor + 1
        while (end < text.length && isWordChar(text[end])) end++
        return if (start < end) start until end else null
    }

    /**
     * Returns the character range [start, end) of the sentence containing [startIndex, endIndex)
     * trimmed of leading/trailing whitespace so it can be highlighted inline accurately.
     */
    fun extractSentenceRange(text: String, startIndex: Int, endIndex: Int): IntRange {
        if (text.isBlank()) return 0 until 0
        val safeStart = startIndex.coerceIn(0, text.lastIndex)
        val safeEnd = endIndex.coerceIn(safeStart, text.length)

        var sStart = safeStart
        while (sStart > 0) {
            if (text[sStart - 1] in SENTENCE_TERMINATORS) break
            sStart--
        }
        var sEnd = safeEnd
        while (sEnd < text.length) {
            val ch = text[sEnd]
            if (ch in SENTENCE_TERMINATORS) {
                if (ch != '\n') sEnd++
                break
            }
            sEnd++
        }
        while (sStart < sEnd && text[sStart].isWhitespace()) sStart++
        while (sEnd > sStart && text[sEnd - 1].isWhitespace()) sEnd--
        return if (sStart < sEnd) sStart until sEnd else 0 until text.length
    }

    /**
     * Extracts short surrounding prefix and suffix context for re-anchoring spans if parsers change.
     */
    fun extractAnchor(text: String, start: Int, end: Int, pad: Int = 24): Pair<String, String> {
        if (text.isBlank() || start < 0 || end <= start || start >= text.length) return "" to ""
        val safeStart = start.coerceIn(0, text.length)
        val safeEnd = end.coerceIn(safeStart, text.length)
        val prefixStart = (safeStart - pad).coerceAtLeast(0)
        val suffixEnd = (safeEnd + pad).coerceAtMost(text.length)
        return text.substring(prefixStart, safeStart) to text.substring(safeEnd, suffixEnd)
    }

    fun cleanWord(raw: String): String {
        var w = raw.trim { !it.isLetterOrDigit() }
        // Trim possessive suffixes like 's or ’s
        if (w.endsWith("'s", ignoreCase = true) || w.endsWith("’s", ignoreCase = true)) {
            w = w.dropLast(2)
        }
        return w.trim { !it.isLetterOrDigit() }
    }

    private fun isWordChar(c: Char): Boolean {
        return Character.isLetterOrDigit(c) || c == '\'' || c == '’' || c == '-'
    }

    private fun extractSentence(text: String, wordStart: Int, wordEnd: Int): String {
        val range = extractSentenceRange(text, wordStart, wordEnd)
        val sStart = range.first
        val sEnd = (range.last + 1).coerceAtMost(text.length)

        var sentence = text.substring(sStart, sEnd)
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimStart('"', '“', '‘', '-', '•', ' ')

        // Keep long unpunctuated spans compact for clean Groq prompts and flashcards.
        if (sentence.length > 260) {
            val relativeCenter = ((wordStart + wordEnd) / 2 - sStart).coerceIn(0, sentence.length)
            val windowStart = (relativeCenter - 110).coerceAtLeast(0)
            val windowEnd = (relativeCenter + 110).coerceAtMost(sentence.length)
            val clippedStart = if (windowStart > 0) sentence.indexOf(' ', windowStart).takeIf { it in 0 until windowEnd } ?: windowStart else 0
            val clippedEnd = if (windowEnd < sentence.length) sentence.lastIndexOf(' ', windowEnd).takeIf { it > clippedStart } ?: windowEnd else sentence.length
            sentence = (if (clippedStart > 0) "…" else "") +
                sentence.substring(clippedStart, clippedEnd).trim() +
                (if (clippedEnd < sentence.length) "…" else "")
        }

        return sentence
    }
}
