package com.studymind.backend.chat.dto

import jakarta.validation.constraints.NotEmpty
import java.util.UUID

data class UpdateConversationDocumentsRequest(
    @field:NotEmpty(message = "At least one document ID is required")
    val documentIds: List<UUID>? = null
)
