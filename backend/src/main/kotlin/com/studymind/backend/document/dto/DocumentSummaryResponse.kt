package com.studymind.backend.document.dto

import com.studymind.backend.document.enums.SummaryType
import java.time.Instant
import java.util.UUID

data class DocumentSummaryResponse(
    val id: UUID,
    val documentId: UUID,
    val summaryType: SummaryType,
    val content: String,
    val modelName: String,
    val processingVersion: Int,
    val stale: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant
)
