package com.studymind.backend.chat.service

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.rag.RagService
import com.studymind.backend.chat.dto.AskQuestionRequest
import com.studymind.backend.chat.dto.ChatMessageResponse
import com.studymind.backend.chat.dto.MessageSourceResponse
import com.studymind.backend.chat.mapper.ChatMapper
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Service
class ChatMessageService(
    private val chatPersistenceService: ChatPersistenceService,
    private val ragService: RagService,
    private val chatSessionRepository: ChatSessionRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val messageSourceRepository: MessageSourceRepository,
    private val chatMapper: ChatMapper,
    private val ragProperties: RagProperties,
    private val conversationLockRegistry: ConversationLockRegistry
) {
    private val log = LoggerFactory.getLogger(ChatMessageService::class.java)
    private val streamExecutor = Executors.newVirtualThreadPerTaskExecutor()

    private class ClientDisconnectedException : RuntimeException("SSE client disconnected")

    fun sendMessage(
        userId: UUID,
        conversationId: UUID,
        request: AskQuestionRequest
    ): ChatMessageResponse {
        val question = validateQuestion(request.content)

        val context = chatPersistenceService.prepareAskContext(userId, conversationId)

        if (!conversationLockRegistry.tryAcquire(conversationId)) {
            throw BusinessException(ErrorCode.CONVERSATION_GENERATION_IN_PROGRESS)
        }

        return try {
            val ragResponse = ragService.answerQuestion(
                question = question,
                userId = context.userId,
                scopes = context.scopes,
                recentHistory = context.recentHistory,
                studyMode = context.studyMode
            )

            val saved = chatPersistenceService.commitQuestionAndAnswer(
                context = context,
                question = question,
                ragResponse = ragResponse
            )

            log.info(
                "Generated RAG answer messageId={} conversationId={} docScopeCount={} sources={} fallback={}",
                saved.id,
                conversationId,
                context.scopes.size,
                saved.sources.size,
                ragResponse.usedNoContextFallback
            )
            saved
        } finally {
            conversationLockRegistry.release(conversationId)
        }
    }

    fun streamMessage(
        userId: UUID,
        conversationId: UUID,
        request: AskQuestionRequest
    ): SseEmitter {
        val question = validateQuestion(request.content)
        val context = chatPersistenceService.prepareAskContext(userId, conversationId)

        if (!conversationLockRegistry.tryAcquire(conversationId)) {
            throw BusinessException(ErrorCode.CONVERSATION_GENERATION_IN_PROGRESS)
        }

        val emitter = SseEmitter(SSE_TIMEOUT_MS)
        val lockReleased = AtomicBoolean(false)
        val clientDisconnected = AtomicBoolean(false)

        fun releaseLockOnce() {
            if (lockReleased.compareAndSet(false, true)) {
                conversationLockRegistry.release(conversationId)
            }
        }

        emitter.onCompletion {
            clientDisconnected.set(true)
            releaseLockOnce()
        }
        emitter.onTimeout {
            clientDisconnected.set(true)
            releaseLockOnce()
        }
        emitter.onError {
            clientDisconnected.set(true)
            releaseLockOnce()
        }

        fun sendEventOrAbort(name: String, payload: Any) {
            if (clientDisconnected.get()) {
                throw ClientDisconnectedException()
            }
            try {
                emitter.send(
                    SseEmitter.event()
                        .name(name)
                        .data(payload, MediaType.APPLICATION_JSON)
                )
            } catch (ex: IOException) {
                clientDisconnected.set(true)
                throw ClientDisconnectedException()
            } catch (ex: IllegalStateException) {
                clientDisconnected.set(true)
                throw ClientDisconnectedException()
            }
        }

        streamExecutor.execute {
            try {
                val ragResponse = ragService.streamAnswerQuestion(
                    question = question,
                    userId = context.userId,
                    scopes = context.scopes,
                    recentHistory = context.recentHistory,
                    studyMode = context.studyMode,
                    onStatus = { stage, message ->
                        sendEventOrAbort("status", mapOf("stage" to stage, "message" to message))
                    },
                    onCandidateSources = { citations ->
                        val sourceDtos = citations.map { c ->
                            MessageSourceResponse(
                                id = UUID.randomUUID(),
                                documentId = c.documentId,
                                documentName = c.documentName,
                                qdrantPointId = c.qdrantPointId,
                                pageNumber = c.pageNumber,
                                excerpt = c.excerpt,
                                relevanceScore = c.relevanceScore,
                                processingVersion = c.processingVersion,
                                sourceOrder = c.sourceOrder
                            )
                        }
                        sendEventOrAbort("sources", sourceDtos)
                    },
                    onDelta = { deltaText ->
                        sendEventOrAbort("delta", mapOf("text" to deltaText))
                    }
                )

                if (clientDisconnected.get()) {
                    throw ClientDisconnectedException()
                }

                val saved = chatPersistenceService.commitQuestionAndAnswer(
                    context = context,
                    question = question,
                    ragResponse = ragResponse
                )

                sendEventOrAbort("done", saved)
                emitter.complete()

                log.info(
                    "Streamed RAG answer messageId={} conversationId={} docScopeCount={} sources={} fallback={}",
                    saved.id,
                    conversationId,
                    context.scopes.size,
                    saved.sources.size,
                    ragResponse.usedNoContextFallback
                )
            } catch (_: ClientDisconnectedException) {
                log.info("SSE client disconnected during generation conversationId={}", conversationId)
                runCatching { emitter.complete() }
            } catch (ex: BusinessException) {
                log.warn("SSE chat stream business error conversationId={} code={}", conversationId, ex.errorCode.code)
                if (!clientDisconnected.get()) {
                    runCatching {
                        emitter.send(
                            SseEmitter.event()
                                .name("error")
                                .data(
                                    mapOf(
                                        "code" to ex.errorCode.code,
                                        "message" to ex.message,
                                        "status" to ex.errorCode.httpStatus.value()
                                    ),
                                    MediaType.APPLICATION_JSON
                                )
                        )
                    }
                    runCatching { emitter.complete() }
                }
            } catch (ex: Throwable) {
                log.error("SSE chat stream unexpected error conversationId={}", conversationId, ex)
                if (!clientDisconnected.get()) {
                    runCatching {
                        emitter.send(
                            SseEmitter.event()
                                .name("error")
                                .data(
                                    mapOf(
                                        "code" to ErrorCode.LLM_SERVICE_ERROR.code,
                                        "message" to "Không thể tạo phản hồi AI lúc này. Vui lòng thử lại.",
                                        "status" to ErrorCode.LLM_SERVICE_ERROR.httpStatus.value()
                                    ),
                                    MediaType.APPLICATION_JSON
                                )
                        )
                    }
                    runCatching { emitter.complete() }
                }
            } finally {
                releaseLockOnce()
            }
        }

        return emitter
    }

    fun regenerateMessage(
        userId: UUID,
        messageId: UUID
    ): ChatMessageResponse {
        val conversationId = chatPersistenceService.resolveConversationIdForMessage(userId, messageId)

        if (!conversationLockRegistry.tryAcquire(conversationId)) {
            throw BusinessException(ErrorCode.CONVERSATION_GENERATION_IN_PROGRESS)
        }

        return try {
            val context = chatPersistenceService.prepareRegenerateContext(userId, messageId)

            val ragResponse = ragService.answerQuestion(
                question = context.userQuestion,
                userId = context.userId,
                scopes = context.scopes,
                recentHistory = context.recentHistory,
                studyMode = context.studyMode
            )

            val updated = chatPersistenceService.commitRegeneratedAnswer(
                context = context,
                ragResponse = ragResponse
            )

            log.info(
                "Regenerated ASSISTANT answer messageId={} conversationId={} docScopeCount={} sources={} fallback={}",
                updated.id,
                conversationId,
                context.scopes.size,
                updated.sources.size,
                ragResponse.usedNoContextFallback
            )
            updated
        } finally {
            conversationLockRegistry.release(conversationId)
        }
    }

    @Transactional(readOnly = true)
    fun listMessages(
        userId: UUID,
        conversationId: UUID,
        page: Int = DEFAULT_PAGE,
        size: Int = DEFAULT_SIZE,
        sortRaw: String? = null
    ): PageResponse<ChatMessageResponse> {
        validatePagination(page, size)
        val direction = parseSortDirection(sortRaw)

        if (!chatSessionRepository.existsByIdAndUser_Id(conversationId, userId)) {
            throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)
        }

        val pageRequest = PageRequest.of(page, size)
        val messagePage = if (direction == Sort.Direction.ASC) {
            chatMessageRepository.findAllBySession_IdOrderByMessageOrderAsc(conversationId, pageRequest)
        } else {
            chatMessageRepository.findAllBySession_IdOrderByMessageOrderDesc(conversationId, pageRequest)
        }

        val messageIds = messagePage.content.mapNotNull { it.id }
        val sourcesByMessageId = if (messageIds.isEmpty()) {
            emptyMap()
        } else {
            messageSourceRepository
                .findAllByMessage_IdInOrderByMessage_IdAscSourceOrderAsc(messageIds)
                .groupBy { it.message.id!! }
        }

        val mapped = messagePage.map { message ->
            chatMapper.toMessageResponse(
                message = message,
                sources = sourcesByMessageId[message.id!!].orEmpty()
            )
        }

        return PageResponse.from(mapped)
    }

    @Transactional(readOnly = true)
    fun getMessageDetail(
        userId: UUID,
        messageId: UUID
    ): ChatMessageResponse {
        val message = chatMessageRepository.findByIdAndUserId(messageId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)

        val sources = messageSourceRepository.findAllByMessage_IdOrderBySourceOrderAsc(messageId)
        return chatMapper.toMessageResponse(message, sources)
    }

    @Transactional(readOnly = true)
    fun getMessageSources(
        userId: UUID,
        messageId: UUID
    ): List<MessageSourceResponse> {
        chatMessageRepository.findByIdAndUserId(messageId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)

        return messageSourceRepository
            .findAllByMessage_IdOrderBySourceOrderAsc(messageId)
            .map { chatMapper.toSourceResponse(it) }
    }

    private fun validateQuestion(raw: String?): String {
        val cleaned = raw.orEmpty()
            .filter { ch -> ch == '\n' || ch == '\t' || (ch >= ' ' && ch != '\u007F') }
            .trim()
        if (cleaned.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("content" to "Question content must not be blank")
            )
        }
        val maxLen = ragProperties.maxQuestionCharacters
        if (cleaned.length > maxLen) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("content" to "Question content must not exceed $maxLen characters")
            )
        }
        return cleaned
    }

    private fun validatePagination(page: Int, size: Int) {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_PAGINATION,
                message = "Invalid pagination parameters: page must be >= 0 and size must be between 1 and $MAX_PAGE_SIZE"
            )
        }
    }

    private fun parseSortDirection(sortRaw: String?): Sort.Direction {
        val effective = sortRaw?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_SORT
        val parts = effective.split(",")
        if (parts.size > 2) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort parameter '$effective'. Expected format: messageOrder,(asc|desc)"
            )
        }

        val field = parts[0].trim()
        if (field !in ALLOWED_SORT_FIELDS) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort field '$field'. Allowed fields: ${ALLOWED_SORT_FIELDS.joinToString(", ")}"
            )
        }

        return if (parts.size == 2) {
            when (parts[1].trim().lowercase()) {
                "asc" -> Sort.Direction.ASC
                "desc" -> Sort.Direction.DESC
                else -> throw BusinessException(
                    errorCode = ErrorCode.INVALID_SORT_FIELD,
                    message = "Invalid sort direction '${parts[1].trim()}'. Allowed values: asc, desc"
                )
            }
        } else {
            Sort.Direction.ASC
        }
    }

    companion object {
        const val DEFAULT_PAGE = 0
        const val DEFAULT_SIZE = 20
        const val MAX_PAGE_SIZE = 100
        const val DEFAULT_SORT = "messageOrder,asc"
        private const val SSE_TIMEOUT_MS = 180_000L

        private val ALLOWED_SORT_FIELDS = setOf("messageOrder", "createdAt")
    }
}
