package com.example.studymind_frontend.feature.document.data.remote

import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import java.net.URLDecoder

/**
 * Extracts UTF-8 filenames from HTTP Content-Disposition headers (RFC 5987 `filename*=UTF-8''...`
 * emitted by Spring ContentDisposition.builder(...).filename(name, UTF_8)) while preserving the
 * real document extension (`.pdf`, `.pptx`, `.docx`).
 */
object ContentDispositionParser {

    private val RFC5987_REGEX = Regex("""filename\*\s*=\s*UTF-8''([^;\r\n]+)""", RegexOption.IGNORE_CASE)
    private val QUOTED_FILENAME_REGEX = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val PLAIN_FILENAME_REGEX = Regex("""filename\s*=\s*([^;\r\n"]+)""", RegexOption.IGNORE_CASE)

    fun extractFileName(
        contentDisposition: String?,
        fallback: String,
        contentType: String? = null
    ): String {
        val raw = contentDisposition?.trim()
        if (!raw.isNullOrEmpty()) {
            RFC5987_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { encoded ->
                val decoded = runCatching { URLDecoder.decode(encoded.trim(), "UTF-8") }.getOrNull()
                if (!decoded.isNullOrBlank()) return sanitizeDownloadName(decoded, fallback, contentType)
            }
            QUOTED_FILENAME_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { quoted ->
                if (quoted.isNotBlank()) return sanitizeDownloadName(quoted.trim(), fallback, contentType)
            }
            PLAIN_FILENAME_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { plain ->
                if (plain.isNotBlank()) return sanitizeDownloadName(plain.trim(), fallback, contentType)
            }
        }
        return sanitizeDownloadName(fallback, "document.pdf", contentType)
    }

    private fun sanitizeDownloadName(name: String, fallback: String, contentType: String?): String {
        val cleaned = name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""[<>:"/\\|?*\u0000-\u001F]"""), "_")
            .trim()
        val formatFromHeader = DocumentSourceFormat.fromMimeType(contentType)
        val formatFromFallback = DocumentSourceFormat.fromFileName(fallback)
        val defaultExt = (formatFromHeader ?: formatFromFallback ?: DocumentSourceFormat.PDF).extension
        val resolved = cleaned.ifBlank { fallback.ifBlank { "document$defaultExt" } }
        return if (DocumentSourceFormat.fromFileName(resolved) != null) resolved else "$resolved$defaultExt"
    }
}
