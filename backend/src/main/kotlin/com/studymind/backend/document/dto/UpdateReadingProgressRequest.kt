package com.studymind.backend.document.dto

import jakarta.validation.constraints.Min

data class UpdateReadingProgressRequest(
    @field:Min(value = 1, message = "lastReadPage must be at least 1")
    val lastReadPage: Int
)
