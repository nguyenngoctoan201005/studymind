package com.example.studymind_frontend.feature.document.domain.validation

import com.example.studymind_frontend.core.config.AppConfig
import java.util.Locale

/**
 * Mirrors Backend DocumentService & FileStorageService constraints:
 * - title: 1..255 chars
 * - file: PDF (.pdf / application/pdf), > 0 bytes, <= 20 MB
 */
object DocumentValidation {
    const val MAX_TITLE_LENGTH = 255

    fun validateTitle(raw: String): String? {
        val cleaned = raw.trim()
        return when {
            cleaned.isEmpty() -> "Vui lòng nhập tiêu đề tài liệu."
            cleaned.length > MAX_TITLE_LENGTH -> "Tiêu đề không được vượt quá $MAX_TITLE_LENGTH ký tự."
            else -> null
        }
    }

    fun validateOptionalUploadTitle(raw: String): String? {
        val cleaned = raw.trim()
        return if (cleaned.length > MAX_TITLE_LENGTH) {
            "Tiêu đề không được vượt quá $MAX_TITLE_LENGTH ký tự."
        } else {
            null
        }
    }

    fun validatePdfSelection(
        fileName: String,
        mimeType: String?,
        sizeBytes: Long
    ): String? {
        val lowerName = fileName.trim().lowercase(Locale.ROOT)
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val hasSupportedExt = lowerName.endsWith(".pdf") ||
            lowerName.endsWith(".pptx") ||
            lowerName.endsWith(".docx")
        val hasSupportedMime = normalizedMime == "application/pdf" ||
            normalizedMime == "application/vnd.openxmlformats-officedocument.presentationml.presentation" ||
            normalizedMime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

        return when {
            !hasSupportedExt && !hasSupportedMime ->
                "Chỉ hỗ trợ tệp định dạng PDF (.pdf), PowerPoint (.pptx) hoặc Word (.docx)."
            sizeBytes == 0L ->
                "Tệp được chọn đang trống (0 byte)."
            sizeBytes > AppConfig.MAX_PDF_UPLOAD_BYTES ->
                "Dung lượng tệp vượt quá giới hạn tối đa 20 MB."
            else -> null
        }
    }

    fun suggestTitleFromFileName(fileName: String): String {
        val stripped = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("(?i)\\.(pdf|pptx|docx)$"), "")
            .trim()
        return stripped.take(MAX_TITLE_LENGTH)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 0L) return "Không rõ"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }

    fun isLikelyUnrecoverablePdfError(errorMessage: String?): Boolean {
        if (errorMessage.isNullOrBlank()) return false
        val lower = errorMessage.lowercase(Locale.ROOT)
        return lower.contains("scanned") ||
            lower.contains("image-only") ||
            lower.contains("no extractable text") ||
            lower.contains("encrypted") ||
            lower.contains("password") ||
            lower.contains("max pages") ||
            lower.contains("500")
    }
}
