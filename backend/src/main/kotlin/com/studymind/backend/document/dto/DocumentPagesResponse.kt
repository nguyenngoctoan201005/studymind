package com.studymind.backend.document.dto

import com.studymind.backend.document.enums.DocumentSourceFormat
import java.util.UUID

data class DocumentPageResponse(
    val pageNumber: Int,
    val pageTitle: String?,
    val content: String
)

data class DocumentPagesResponse(
    val documentId: UUID,
    val title: String,
    val sourceFormat: DocumentSourceFormat,
    val totalPages: Int,
    val pages: List<DocumentPageResponse>
)
