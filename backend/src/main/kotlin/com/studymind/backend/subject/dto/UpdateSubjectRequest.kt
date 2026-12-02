package com.studymind.backend.subject.dto

import jakarta.validation.constraints.Size

data class UpdateSubjectRequest(
    @field:Size(max = 150, message = "Subject name must not exceed 150 characters")
    val name: String? = null,

    @field:Size(max = 2000, message = "Description must not exceed 2000 characters")
    val description: String? = null
)
