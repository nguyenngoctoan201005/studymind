package com.studymind.backend.chat.dto

import com.studymind.backend.chat.enums.MessageRole
import java.time.Instant
import java.util.UUID

data class ChatMessageResponse(
    val id: UUID,
    val conversationId: UUID,
    val role: MessageRole,
    val content: String,
    val messageOrder: Int,
    val modelName: String?,
    val sources: List<MessageSourceResponse>,
    val createdAt: Instant
)
