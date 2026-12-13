package com.studymind.backend.document.mapper

import com.studymind.backend.document.dto.DocumentResponse
import com.studymind.backend.document.dto.DocumentStatusResponse
import com.studymind.backend.document.entity.Document
import org.springframework.stereotype.Component
import java.time.Instant
import kotlin.math.roundToInt

@Component
class DocumentMapper {
    fun toResponse(document: Document): DocumentResponse {
        val documentId = requireNotNull(document.id) { "Document ID must not be null" }
        val now = Instant.now()
        val totalPages = document.totalPages
        val safeMaxRead = document.maxReadPage.coerceAtLeast(0)
        val progressPercent = if (totalPages != null && totalPages > 0) {
            ((safeMaxRead.toDouble() / totalPages.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        return DocumentResponse(
            id = documentId,
            title = document.title,
            fileName = document.fileName,
            fileSize = document.fileSize,
            contentType = document.contentType,
            totalPages = totalPages,
            totalChunks = document.totalChunks,
            processingVersion = document.processingVersion,
            status = document.status,
            subjectId = document.subject?.id,
            processedAt = document.processedAt,
            lastReadPage = document.lastReadPage,
            maxReadPage = safeMaxRead,
            readingProgressPercent = progressPercent,
            lastOpenedAt = document.lastOpenedAt,
            createdAt = document.createdAt ?: now,
            updatedAt = document.updatedAt ?: now,
            sourceFormat = document.sourceFormat
        )
    }

    fun toStatusResponse(document: Document): DocumentStatusResponse {
        val documentId = requireNotNull(document.id) { "Document ID must not be null" }
        val now = Instant.now()
        return DocumentStatusResponse(
            documentId = documentId,
            status = document.status,
            errorMessage = sanitizeErrorMessage(document.errorMessage),
            totalPages = document.totalPages,
            totalChunks = document.totalChunks,
            processingVersion = document.processingVersion,
            processedAt = document.processedAt,
            updatedAt = document.updatedAt ?: now
        )
    }

    private fun sanitizeErrorMessage(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val firstLine = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return null
        return if (firstLine.length > MAX_ERROR_MESSAGE_LENGTH) {
            firstLine.substring(0, MAX_ERROR_MESSAGE_LENGTH)
        } else {
            firstLine
        }
    }

    companion object {
        private const val MAX_ERROR_MESSAGE_LENGTH = 500
    }
}
