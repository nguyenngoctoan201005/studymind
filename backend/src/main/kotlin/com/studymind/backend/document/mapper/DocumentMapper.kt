package com.studymind.backend.document.mapper

import com.studymind.backend.document.dto.DocumentResponse
import com.studymind.backend.document.dto.DocumentStatusResponse
import com.studymind.backend.document.entity.Document
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class DocumentMapper {
    fun toResponse(document: Document): DocumentResponse {
        val documentId = requireNotNull(document.id) { "Document ID must not be null" }
        val now = Instant.now()
        return DocumentResponse(
            id = documentId,
            title = document.title,
            fileName = document.fileName,
            fileSize = document.fileSize,
            contentType = document.contentType,
            totalPages = document.totalPages,
            totalChunks = document.totalChunks,
            processingVersion = document.processingVersion,
            status = document.status,
            subjectId = document.subject?.id,
            processedAt = document.processedAt,
            createdAt = document.createdAt ?: now,
            updatedAt = document.updatedAt ?: now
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
