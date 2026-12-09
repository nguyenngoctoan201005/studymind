package com.studymind.backend.document.service

import org.springframework.stereotype.Service
import java.text.Normalizer

@Service
class TextPreprocessingService {
    fun preprocess(rawText: String?): String {
        if (rawText.isNullOrBlank()) return ""

        val nfc = Normalizer.normalize(rawText, Normalizer.Form.NFC)
        val cleaned = buildString(nfc.length) {
            var i = 0
            while (i < nfc.length) {
                val ch = nfc[i]
                when {
                    ch == '\r' -> {
                        append('\n')
                        if (i + 1 < nfc.length && nfc[i + 1] == '\n') {
                            i++
                        }
                    }
                    ch == '\n' -> append('\n')
                    ch == '\t' || ch == '\u00A0' -> append(' ')
                    ch == '\u00AD' || ch == '\u200B' || ch == '\uFEFF' -> Unit
                    ch.code < 0x20 || ch.code == 0x7F -> Unit
                    else -> append(ch)
                }
                i++
            }
        }

        val normalizedLines = cleaned
            .split('\n')
            .map { line -> HORIZONTAL_SPACES_REGEX.replace(line, " ").trim() }

        val mergedLines = unwrapSoftLineBreaks(normalizedLines)
        val joined = mergedLines.joinToString("\n")
        return EXCESS_NEWLINES_REGEX.replace(joined, "\n\n").trim()
    }

    /**
     * Removes repetitive running headers/footers and standalone page numbers across multi-page PDFs
     * so embeddings and summaries are not polluted by boilerplate page chrome.
     */
    fun stripRepeatedHeadersAndFooters(pages: List<ExtractedPage>): List<ExtractedPage> {
        if (pages.size < MIN_PAGES_FOR_CHROME_REMOVAL) return pages

        val pageLineLists = pages.map { page -> page.text.split('\n') }
        val firstLineCounts = mutableMapOf<String, Int>()
        val lastLineCounts = mutableMapOf<String, Int>()

        for (lines in pageLineLists) {
            val first = lines.firstOrNull { it.isNotBlank() }?.trim()
            if (first != null && first.length <= MAX_CHROME_LINE_LENGTH) {
                val key = normalizeChromeSignature(first)
                firstLineCounts[key] = (firstLineCounts[key] ?: 0) + 1
            }
            val last = lines.lastOrNull { it.isNotBlank() }?.trim()
            if (last != null && last.length <= MAX_CHROME_LINE_LENGTH) {
                val key = normalizeChromeSignature(last)
                lastLineCounts[key] = (lastLineCounts[key] ?: 0) + 1
            }
        }

        val threshold = kotlin.math.ceil(pages.size * CHROME_REPEAT_RATIO).toInt().coerceAtLeast(3)
        val repeatedHeaders = firstLineCounts.filterValues { it >= threshold }.keys
        val repeatedFooters = lastLineCounts.filterValues { it >= threshold }.keys

        return pages.mapIndexed { idx, page ->
            val lines = pageLineLists[idx].toMutableList()

            val firstIdx = lines.indexOfFirst { it.isNotBlank() }
            if (firstIdx >= 0) {
                val firstText = lines[firstIdx].trim()
                if (isRemovableChromeLine(firstText, repeatedHeaders)) {
                    lines.removeAt(firstIdx)
                }
            }

            val lastIdx = lines.indexOfLast { it.isNotBlank() }
            if (lastIdx >= 0) {
                val lastText = lines[lastIdx].trim()
                if (isRemovableChromeLine(lastText, repeatedFooters)) {
                    lines.removeAt(lastIdx)
                }
            }

            val rebuilt = EXCESS_NEWLINES_REGEX.replace(lines.joinToString("\n"), "\n\n").trim()
            if (rebuilt.isBlank()) page else page.copy(text = rebuilt)
        }
    }

    private fun unwrapSoftLineBreaks(lines: List<String>): List<String> {
        if (lines.size <= 1) return lines

        val result = mutableListOf<String>()
        for (line in lines) {
            if (line.isEmpty() || result.isEmpty() || result.last().isEmpty()) {
                result.add(line)
                continue
            }

            val prev = result.last()
            if (shouldMergeBrokenHyphen(prev, line)) {
                result[result.lastIndex] = prev.dropLast(1) + line
            } else if (shouldMergeContinuationLine(prev, line)) {
                result[result.lastIndex] = "$prev $line"
            } else {
                result.add(line)
            }
        }
        return result
    }

    private fun shouldMergeBrokenHyphen(prev: String, next: String): Boolean {
        if (prev.length < 3 || !prev.endsWith("-")) return false
        val beforeHyphen = prev[prev.length - 2]
        val firstNext = next.firstOrNull() ?: return false
        return beforeHyphen.isLetter() && firstNext.isLetter() && firstNext.isLowerCase()
    }

    private fun shouldMergeContinuationLine(prev: String, next: String): Boolean {
        if (prev.length < MIN_WRAP_LINE_LENGTH) return false
        val lastChar = prev.lastOrNull() ?: return false
        if (lastChar in SENTENCE_END_CHARS) return false
        if (LIST_OR_HEADING_PREFIX_REGEX.containsMatchIn(next)) return false
        val firstNext = next.firstOrNull() ?: return false
        return firstNext.isLetter() && firstNext.isLowerCase()
    }

    private fun normalizeChromeSignature(line: String): String =
        DIGIT_RUN_REGEX.replace(line.lowercase().trim(), "#")

    private fun isRemovableChromeLine(line: String, repeatedSignatures: Set<String>): Boolean {
        if (line.length > MAX_CHROME_LINE_LENGTH) return false
        if (STANDALONE_PAGE_NUMBER_REGEX.matches(line)) return true
        return normalizeChromeSignature(line) in repeatedSignatures
    }

    companion object {
        private const val MIN_WRAP_LINE_LENGTH = 35
        private const val MIN_PAGES_FOR_CHROME_REMOVAL = 4
        private const val MAX_CHROME_LINE_LENGTH = 90
        private const val CHROME_REPEAT_RATIO = 0.6

        private val SENTENCE_END_CHARS = setOf('.', '!', '?', '…', ':', ';')
        private val HORIZONTAL_SPACES_REGEX = Regex("[ \\t\\f\\u000B]+")
        private val EXCESS_NEWLINES_REGEX = Regex("\\n{3,}")
        private val DIGIT_RUN_REGEX = Regex("\\d+")
        private val LIST_OR_HEADING_PREFIX_REGEX = Regex(
            "^([•●▪◦\\-*+]|\\d+[.)]|\\([a-zA-Z0-9]+\\)|[IVXLCDM]+\\.)\\s+"
        )
        private val STANDALONE_PAGE_NUMBER_REGEX = Regex(
            "^(?:[-–—]\\s*)?(?:(?:trang|page|tr\\.|p\\.)\\s*)?\\d{1,4}(?:\\s*/\\s*\\d{1,4})?(?:\\s*[-–—])?$",
            RegexOption.IGNORE_CASE
        )
    }
}
