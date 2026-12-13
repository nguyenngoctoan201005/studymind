package com.studymind.backend.chat.dto

import com.studymind.backend.chat.enums.StudyMode
import jakarta.validation.constraints.Size

data class UpdateChatSessionRequest(
    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String? = null,

    val studyMode: StudyMode? = null
)
