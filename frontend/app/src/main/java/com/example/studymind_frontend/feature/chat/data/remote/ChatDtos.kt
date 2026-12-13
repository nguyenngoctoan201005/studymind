package com.example.studymind_frontend.feature.chat.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class ConversationDocumentSummaryDto(
    val id: String,
    val title: String,
    val fileName: String,
    val status: String,
    val totalPages: Int? = null,
    val totalChunks: Int = 0
)

@Serializable
data class ChatSessionResponseDto(
    val id: String,
    val title: String,
    val studyMode: String = "QA",
    val documentId: String? = null,
    val document: ConversationDocumentSummaryDto? = null,
    val documentIds: List<String> = emptyList(),
    val documents: List<ConversationDocumentSummaryDto> = emptyList(),
    val messageCount: Long = 0L,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
data class MessageSourceResponseDto(
    val id: String,
    val documentId: String? = null,
    val documentName: String,
    val qdrantPointId: String,
    val pageNumber: Int,
    val excerpt: String,
    val relevanceScore: Double,
    val processingVersion: Int,
    val sourceOrder: Int
)

@Serializable
data class ChatMessageResponseDto(
    val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val messageOrder: Int,
    val modelName: String? = null,
    val sources: List<MessageSourceResponseDto> = emptyList(),
    val createdAt: String
)

@Serializable
data class CreateChatSessionRequestDto(
    val documentIds: List<String>,
    val title: String? = null,
    val studyMode: String? = null
)

@Serializable
data class UpdateChatSessionRequestDto(
    val title: String? = null,
    val studyMode: String? = null
)

@Serializable
data class UpdateConversationDocumentsRequestDto(
    val documentIds: List<String>
)

@Serializable
data class AskQuestionRequestDto(
    val content: String
)
