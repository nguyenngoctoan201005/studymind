package com.studymind.backend.document.dto

import jakarta.validation.constraints.Size

data class UpdateDocumentRequest(
    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String? = null
)
