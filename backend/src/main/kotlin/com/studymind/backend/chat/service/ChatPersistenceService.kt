package com.studymind.backend.chat.service

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.llm.LlmMessageRole
import com.studymind.backend.ai.model.RagResponse
import com.studymind.backend.ai.rag.ConversationHistoryTurn
import com.studymind.backend.ai.rag.DocumentSearchScope
import com.studymind.backend.chat.dto.ChatMessageResponse
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.enums.StudyMode
import com.studymind.backend.chat.mapper.ChatMapper
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

data class PreparedAskContext(
    val conversationId: UUID,
    val userId: UUID,
    val studyMode: StudyMode,
    val scopes: List<DocumentSearchScope>,
    val recentHistory: List<ConversationHistoryTurn>
) {
    val scopeVersionMap: Map<UUID, Int>
        get() = scopes.associate { it.documentId to it.processingVersion }
}

data class PreparedRegenerateContext(
    val conversationId: UUID,
    val userId: UUID,
    val studyMode: StudyMode,
    val assistantMessageId: UUID,
    val assistantMessageOrder: Int,
    val userQuestion: String,
    val scopes: List<DocumentSearchScope>,
    val recentHistory: List<ConversationHistoryTurn>
) {
    val scopeVersionMap: Map<UUID, Int>
        get() = scopes.associate { it.documentId to it.processingVersion }
}

@Service
class ChatPersistenceService(
    private val chatSessionRepository: ChatSessionRepository,
    private val chatSessionDocumentRepository: ChatSessionDocumentRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val messageSourceRepository: MessageSourceRepository,
    private val documentRepository: DocumentRepository,
    private val chatMapper: ChatMapper,
    private val ragProperties: RagProperties
) {
    @Transactional(readOnly = true)
    fun prepareAskContext(userId: UUID, conversationId: UUID): PreparedAskContext {
        val session = chatSessionRepository.findByIdAndUser_Id(conversationId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        val activeScopes = loadActiveReadyScopes(conversationId)
        val recentHistory = loadRecentHistory(conversationId, beforeOrder = null)

        return PreparedAskContext(
            conversationId = conversationId,
            userId = userId,
            studyMode = session.studyMode,
            scopes = activeScopes,
            recentHistory = recentHistory
        )
    }

    @Transactional
    fun commitQuestionAndAnswer(
        context: PreparedAskContext,
        question: String,
        ragResponse: RagResponse
    ): ChatMessageResponse {
        val session = chatSessionRepository.findByIdAndUserIdForUpdate(context.conversationId, context.userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        verifyScopeUnchanged(context.conversationId, context.scopeVersionMap)

        val lastOrder = chatMessageRepository
            .findFirstBySession_IdOrderByMessageOrderDesc(context.conversationId)
            ?.messageOrder ?: 0

        chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = session,
                role = MessageRole.USER,
                content = question,
                messageOrder = lastOrder + 1
            )
        )

        val assistantMessage = chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = ragResponse.answer,
                messageOrder = lastOrder + 2,
                modelName = ragResponse.modelName
            )
        )

        val savedSources = persistCitations(assistantMessage, ragResponse)

        session.updatedAt = Instant.now()
        chatSessionRepository.saveAndFlush(session)

        return chatMapper.toMessageResponse(assistantMessage, savedSources)
    }

    @Transactional(readOnly = true)
    fun resolveConversationIdForMessage(userId: UUID, messageId: UUID): UUID {
        val message = chatMessageRepository.findByIdAndUserId(messageId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)
        return requireNotNull(message.session.id)
    }

    @Transactional(readOnly = true)
    fun prepareRegenerateContext(userId: UUID, messageId: UUID): PreparedRegenerateContext {
        val target = chatMessageRepository.findByIdAndUserId(messageId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)

        if (target.role != MessageRole.ASSISTANT) {
            throw BusinessException(
                errorCode = ErrorCode.MESSAGE_REGENERATE_CONFLICT,
                message = "Only ASSISTANT messages can be regenerated"
            )
        }

        val conversationId = requireNotNull(target.session.id)
        val latestMessage = chatMessageRepository.findFirstBySession_IdOrderByMessageOrderDesc(conversationId)
        if (latestMessage?.id != target.id) {
            throw BusinessException(
                errorCode = ErrorCode.MESSAGE_REGENERATE_CONFLICT,
                message = "Only the latest ASSISTANT message in a conversation can be regenerated"
            )
        }

        val precedingUserMsg = chatMessageRepository
            .findFirstBySession_IdAndRoleAndMessageOrderLessThanOrderByMessageOrderDesc(
                sessionId = conversationId,
                role = MessageRole.USER,
                messageOrder = target.messageOrder
            )
            ?: throw BusinessException(
                errorCode = ErrorCode.MESSAGE_REGENERATE_CONFLICT,
                message = "Corresponding USER question for this ASSISTANT message was not found"
            )

        val activeScopes = loadActiveReadyScopes(conversationId)
        val recentHistory = loadRecentHistory(conversationId, beforeOrder = precedingUserMsg.messageOrder)

        return PreparedRegenerateContext(
            conversationId = conversationId,
            userId = userId,
            studyMode = target.session.studyMode,
            assistantMessageId = requireNotNull(target.id),
            assistantMessageOrder = target.messageOrder,
            userQuestion = precedingUserMsg.content,
            scopes = activeScopes,
            recentHistory = recentHistory
        )
    }

    @Transactional
    fun commitRegeneratedAnswer(
        context: PreparedRegenerateContext,
        ragResponse: RagResponse
    ): ChatMessageResponse {
        val session = chatSessionRepository.findByIdAndUserIdForUpdate(context.conversationId, context.userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        verifyScopeUnchanged(context.conversationId, context.scopeVersionMap)

        val latest = chatMessageRepository.findFirstBySession_IdOrderByMessageOrderDesc(context.conversationId)
        if (latest == null || latest.id != context.assistantMessageId || latest.role != MessageRole.ASSISTANT) {
            throw BusinessException(
                errorCode = ErrorCode.MESSAGE_REGENERATE_CONFLICT,
                message = "Target message is no longer the latest ASSISTANT message in this conversation"
            )
        }

        latest.content = ragResponse.answer
        latest.modelName = ragResponse.modelName
        val updatedMessage = chatMessageRepository.saveAndFlush(latest)

        messageSourceRepository.deleteAllByMessage_Id(context.assistantMessageId)
        messageSourceRepository.flush()

        val savedSources = persistCitations(updatedMessage, ragResponse)

        session.updatedAt = Instant.now()
        chatSessionRepository.saveAndFlush(session)

        return chatMapper.toMessageResponse(updatedMessage, savedSources)
    }

    private fun loadActiveReadyScopes(conversationId: UUID): List<DocumentSearchScope> {
        val readyDocs = chatSessionDocumentRepository
            .findAllWithDocumentBySessionId(conversationId)
            .map { it.document }
            .filter { it.status == DocumentStatus.READY }
            .sortedWith(compareBy({ it.title.lowercase() }, { it.id.toString() }))

        if (readyDocs.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.CONVERSATION_DOCUMENT_UNAVAILABLE,
                message = "Conversation has no active READY linked documents; please select READY documents first"
            )
        }

        return readyDocs.map { doc ->
            DocumentSearchScope(
                documentId = requireNotNull(doc.id),
                documentTitle = doc.title,
                processingVersion = doc.processingVersion
            )
        }
    }

    private fun verifyScopeUnchanged(conversationId: UUID, expectedScopeMap: Map<UUID, Int>) {
        val currentReadyMap = chatSessionDocumentRepository
            .findAllWithDocumentBySessionId(conversationId)
            .map { it.document }
            .filter { it.status == DocumentStatus.READY }
            .associate { requireNotNull(it.id) to it.processingVersion }

        if (currentReadyMap.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.CONVERSATION_DOCUMENT_UNAVAILABLE,
                message = "Conversation no longer has any active READY linked documents"
            )
        }
        if (currentReadyMap != expectedScopeMap) {
            throw BusinessException(ErrorCode.CONVERSATION_SCOPE_CHANGED)
        }
    }

    private fun persistCitations(
        assistantMessage: ChatMessage,
        ragResponse: RagResponse
    ): List<MessageSource> {
        val savedSources = ragResponse.citations.map { citation ->
            messageSourceRepository.save(
                MessageSource(
                    message = assistantMessage,
                    document = documentRepository.getReferenceById(citation.documentId),
                    qdrantPointId = citation.qdrantPointId,
                    documentName = citation.documentName,
                    pageNumber = citation.pageNumber,
                    excerpt = citation.excerpt,
                    relevanceScore = citation.relevanceScore,
                    processingVersion = citation.processingVersion,
                    sourceOrder = citation.sourceOrder
                )
            )
        }
        messageSourceRepository.flush()
        return savedSources
    }

    private fun loadRecentHistory(
        conversationId: UUID,
        beforeOrder: Int?
    ): List<ConversationHistoryTurn> {
        val limit = ragProperties.maxHistoryMessages
        if (limit <= 0) return emptyList()

        val recentDesc = if (beforeOrder == null) {
            chatMessageRepository.findAllBySession_IdOrderByMessageOrderDesc(
                sessionId = conversationId,
                pageable = PageRequest.of(0, limit)
            ).content
        } else {
            chatMessageRepository.findRecentBeforeOrder(
                sessionId = conversationId,
                beforeOrder = beforeOrder,
                pageable = PageRequest.of(0, limit)
            )
        }

        return recentDesc.asReversed().mapNotNull { msg ->
            val role = when (msg.role) {
                MessageRole.USER -> LlmMessageRole.USER
                MessageRole.ASSISTANT -> LlmMessageRole.ASSISTANT
                MessageRole.SYSTEM -> return@mapNotNull null
            }
            ConversationHistoryTurn(role = role, content = msg.content)
        }
    }
}
