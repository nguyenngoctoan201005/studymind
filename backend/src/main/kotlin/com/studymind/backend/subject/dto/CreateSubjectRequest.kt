package com.studymind.backend.subject.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class CreateSubjectRequest(
    @field:NotBlank(message = "Subject name must not be blank")
    @field:Size(max = 150, message = "Subject name must not exceed 150 characters")
    val name: String? = null,

    @field:Size(max = 2000, message = "Description must not exceed 2000 characters")
    val description: String? = null
)
