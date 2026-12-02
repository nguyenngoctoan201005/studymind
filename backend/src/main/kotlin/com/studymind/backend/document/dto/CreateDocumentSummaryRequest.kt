package com.studymind.backend.document.dto

import com.studymind.backend.document.enums.SummaryType

data class CreateDocumentSummaryRequest(
    val summaryType: SummaryType? = null,
    val regenerate: Boolean? = null
)
