package com.example.studymind_frontend.feature.chat.domain.model

import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ASSISTANT
    }
}

enum class ConversationSortOption(val apiValue: String, val label: String) {
    UPDATED_DESC("updatedAt,desc", "Mới cập nhật"),
    CREATED_DESC("createdAt,desc", "Mới tạo nhất"),
    TITLE_ASC("title,asc", "Tên A–Z")
}

data class ConversationDocument(
    val id: String,
    val title: String,
    val fileName: String,
    val status: DocumentStatus,
    val totalPages: Int?,
    val totalChunks: Int
)

data class Conversation(
    val id: String,
    val title: String,
    val documents: List<ConversationDocument>,
    val messageCount: Long,
    val createdAt: String,
    val updatedAt: String
) {
    val readyDocuments: List<ConversationDocument>
        get() = documents.filter { it.status == DocumentStatus.READY }

    val hasReadyDocument: Boolean
        get() = readyDocuments.isNotEmpty()

    val hasUnavailableDocuments: Boolean
        get() = documents.any { it.status != DocumentStatus.READY }
}

data class MessageSource(
    val id: String,
    val documentId: String?,
    val documentName: String,
    val qdrantPointId: String,
    val pageNumber: Int,
    val excerpt: String,
    val relevanceScore: Double,
    val processingVersion: Int,
    val sourceOrder: Int
) {
    /**
     * Qualitative semantic match label based on cosine similarity (never presented as AI accuracy).
     */
    val matchLevelLabel: String
        get() = when {
            relevanceScore >= 0.75 -> "Khớp cao"
            relevanceScore >= 0.50 -> "Khớp khá"
            else -> "Liên quan"
        }
}

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val messageOrder: Int,
    val modelName: String?,
    val sources: List<MessageSource>,
    val createdAt: String,
    val isOptimistic: Boolean = false
)

data class ChatMessagePage(
    val messages: List<ChatMessage>,
    val page: Int,
    val totalPages: Int,
    val isLast: Boolean
)
