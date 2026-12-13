package com.studymind.backend.chat.dto

import com.studymind.backend.chat.enums.StudyMode
import com.studymind.backend.document.enums.DocumentStatus
import java.time.Instant
import java.util.UUID

data class ConversationDocumentSummary(
    val id: UUID,
    val title: String,
    val fileName: String,
    val status: DocumentStatus,
    val totalPages: Int?,
    val totalChunks: Int
)

data class ChatSessionResponse(
    val id: UUID,
    val title: String,
    val studyMode: StudyMode = StudyMode.QA,
    val documentId: UUID?,
    val document: ConversationDocumentSummary?,
    val documentIds: List<UUID>,
    val documents: List<ConversationDocumentSummary>,
    val messageCount: Long,
    val createdAt: Instant,
    val updatedAt: Instant
)
