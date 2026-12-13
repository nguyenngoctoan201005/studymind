package com.studymind.backend.document.enums

import java.util.Locale

enum class DocumentSourceFormat(
    val extension: String,
    val mimeType: String
) {
    PDF(".pdf", "application/pdf"),
    PPTX(".pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    DOCX(".docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    companion object {
        fun fromExtensionOrMime(fileName: String?, contentType: String?): DocumentSourceFormat? {
            val baseName = fileName?.trim()
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.lowercase(Locale.ROOT)
                .orEmpty()
            val normalizedMime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()

            val byExt = when {
                baseName.endsWith(".pdf") -> PDF
                baseName.endsWith(".pptx") -> PPTX
                baseName.endsWith(".docx") -> DOCX
                else -> null
            }
            if (byExt != null) {
                if (normalizedMime.isEmpty() ||
                    normalizedMime == byExt.mimeType ||
                    normalizedMime == "application/octet-stream" ||
                    (byExt != PDF && normalizedMime == "application/zip")
                ) {
                    return byExt
                }
                return null
            }

            return when (normalizedMime) {
                PDF.mimeType -> PDF
                PPTX.mimeType -> PPTX
                DOCX.mimeType -> DOCX
                else -> null
            }
        }
    }
}
