package com.studymind.backend.chat.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UpdateChatSessionRequest(
    @field:NotBlank(message = "Title must not be blank")
    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String? = null
)
