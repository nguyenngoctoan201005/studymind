package com.studymind.backend.document.dto

import com.studymind.backend.document.enums.DocumentStatus
import java.time.Instant
import java.util.UUID

data class DocumentStatusResponse(
    val documentId: UUID,
    val status: DocumentStatus,
    val errorMessage: String?,
    val totalPages: Int?,
    val totalChunks: Int,
    val processingVersion: Int,
    val processedAt: Instant?,
    val updatedAt: Instant
)
