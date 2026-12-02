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

        val joined = normalizedLines.joinToString("\n")
        return EXCESS_NEWLINES_REGEX.replace(joined, "\n\n").trim()
    }

    companion object {
        private val HORIZONTAL_SPACES_REGEX = Regex("[ \\t\\f\\u000B]+")
        private val EXCESS_NEWLINES_REGEX = Regex("\\n{3,}")
    }
}
