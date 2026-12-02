package com.studymind.backend.document.dto

import com.studymind.backend.document.enums.DocumentStatus
import java.util.UUID

data class DocumentProcessingResponse(
    val documentId: UUID,
    val status: DocumentStatus,
    val processingVersion: Int
)
