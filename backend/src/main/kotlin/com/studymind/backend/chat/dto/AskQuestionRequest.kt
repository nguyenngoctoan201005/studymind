package com.studymind.backend.chat.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class AskQuestionRequest(
    @field:NotBlank(message = "Question content must not be blank")
    @field:Size(max = 2000, message = "Question content must not exceed 2000 characters")
    val content: String? = null
)
