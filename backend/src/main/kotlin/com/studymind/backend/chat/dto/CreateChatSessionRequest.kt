package com.studymind.backend.chat.dto

import com.studymind.backend.chat.enums.StudyMode
import jakarta.validation.constraints.Size
import java.util.UUID

data class CreateChatSessionRequest(
    val documentId: UUID? = null,

    val documentIds: List<UUID>? = null,

    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String? = null,

    val studyMode: StudyMode? = null
)
