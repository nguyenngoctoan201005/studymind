package com.example.studymind_frontend.feature.document.data.remote

import java.net.URLDecoder

/**
 * Extracts UTF-8 filenames from HTTP Content-Disposition headers (RFC 5987 `filename*=UTF-8''...`
 * emitted by Spring ContentDisposition.builder(...).filename(name, UTF_8)).
 */
object ContentDispositionParser {

    private val RFC5987_REGEX = Regex("""filename\*\s*=\s*UTF-8''([^;\r\n]+)""", RegexOption.IGNORE_CASE)
    private val QUOTED_FILENAME_REGEX = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val PLAIN_FILENAME_REGEX = Regex("""filename\s*=\s*([^;\r\n"]+)""", RegexOption.IGNORE_CASE)

    fun extractFileName(contentDisposition: String?, fallback: String): String {
        val raw = contentDisposition?.trim()
        if (!raw.isNullOrEmpty()) {
            RFC5987_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { encoded ->
                val decoded = runCatching { URLDecoder.decode(encoded.trim(), "UTF-8") }.getOrNull()
                if (!decoded.isNullOrBlank()) return sanitizeDownloadName(decoded, fallback)
            }
            QUOTED_FILENAME_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { quoted ->
                if (quoted.isNotBlank()) return sanitizeDownloadName(quoted.trim(), fallback)
            }
            PLAIN_FILENAME_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { plain ->
                if (plain.isNotBlank()) return sanitizeDownloadName(plain.trim(), fallback)
            }
        }
        return sanitizeDownloadName(fallback, "document.pdf")
    }

    private fun sanitizeDownloadName(name: String, fallback: String): String {
        val cleaned = name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""[<>:"/\\|?*\u0000-\u001F]"""), "_")
            .trim()
        val resolved = cleaned.ifBlank { fallback.ifBlank { "document.pdf" } }
        return if (resolved.lowercase().endsWith(".pdf")) resolved else "$resolved.pdf"
    }
}
