package com.studymind.backend.chat.mapper

import com.studymind.backend.chat.dto.ChatMessageResponse
import com.studymind.backend.chat.dto.ChatSessionResponse
import com.studymind.backend.chat.dto.ConversationDocumentSummary
import com.studymind.backend.chat.dto.MessageSourceResponse
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.document.entity.Document
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class ChatMapper {
    fun toSessionResponse(
        session: ChatSession,
        linkedDocuments: List<Document>,
        messageCount: Long
    ): ChatSessionResponse {
        val sessionId = requireNotNull(session.id) { "ChatSession ID must not be null" }
        val now = Instant.now()
        val summaries = linkedDocuments
            .sortedWith(compareBy<Document>({ it.title.lowercase() }, { it.id.toString() }))
            .map { toDocumentSummary(it) }
        val primary = summaries.firstOrNull()

        return ChatSessionResponse(
            id = sessionId,
            title = session.title,
            studyMode = session.studyMode,
            documentId = primary?.id,
            document = primary,
            documentIds = summaries.map { it.id },
            documents = summaries,
            messageCount = messageCount,
            createdAt = session.createdAt ?: now,
            updatedAt = session.updatedAt ?: now
        )
    }

    fun toDocumentSummary(document: Document): ConversationDocumentSummary {
        val documentId = requireNotNull(document.id) { "Document ID must not be null" }
        return ConversationDocumentSummary(
            id = documentId,
            title = document.title,
            fileName = document.fileName,
            status = document.status,
            totalPages = document.totalPages,
            totalChunks = document.totalChunks
        )
    }

    fun toMessageResponse(
        message: ChatMessage,
        sources: List<MessageSource>
    ): ChatMessageResponse {
        val messageId = requireNotNull(message.id) { "ChatMessage ID must not be null" }
        val sessionId = requireNotNull(message.session.id) { "ChatMessage session ID must not be null" }
        return ChatMessageResponse(
            id = messageId,
            conversationId = sessionId,
            role = message.role,
            content = message.content,
            messageOrder = message.messageOrder,
            modelName = message.modelName,
            sources = sources.map { toSourceResponse(it) },
            createdAt = message.createdAt ?: Instant.now()
        )
    }

    fun toSourceResponse(source: MessageSource): MessageSourceResponse {
        val sourceId = requireNotNull(source.id) { "MessageSource ID must not be null" }
        return MessageSourceResponse(
            id = sourceId,
            documentId = source.document?.id,
            documentName = source.documentName,
            qdrantPointId = source.qdrantPointId,
            pageNumber = source.pageNumber,
            excerpt = source.excerpt,
            relevanceScore = source.relevanceScore,
            processingVersion = source.processingVersion,
            sourceOrder = source.sourceOrder
        )
    }
}
