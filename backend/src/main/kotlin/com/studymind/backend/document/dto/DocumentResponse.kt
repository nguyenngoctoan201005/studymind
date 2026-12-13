package com.studymind.backend.document.dto

import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.document.enums.DocumentStatus
import java.time.Instant
import java.util.UUID

data class DocumentResponse(
    val id: UUID,
    val title: String,
    val fileName: String,
    val fileSize: Long,
    val contentType: String,
    val totalPages: Int?,
    val totalChunks: Int,
    val processingVersion: Int,
    val status: DocumentStatus,
    val subjectId: UUID?,
    val processedAt: Instant?,
    val lastReadPage: Int? = null,
    val maxReadPage: Int = 0,
    val readingProgressPercent: Int = 0,
    val lastOpenedAt: Instant? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF
)
