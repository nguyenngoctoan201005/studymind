package com.studymind.backend.chat.service

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.chat.dto.ChatSessionResponse
import com.studymind.backend.chat.dto.ConversationDocumentSummary
import com.studymind.backend.chat.dto.CreateChatSessionRequest
import com.studymind.backend.chat.dto.UpdateChatSessionRequest
import com.studymind.backend.chat.dto.UpdateConversationDocumentsRequest
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.ChatSessionDocument
import com.studymind.backend.chat.entity.ChatSessionDocumentId
import com.studymind.backend.chat.enums.StudyMode
import com.studymind.backend.chat.mapper.ChatMapper
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.user.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class ChatSessionService(
    private val chatSessionRepository: ChatSessionRepository,
    private val chatSessionDocumentRepository: ChatSessionDocumentRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val documentRepository: DocumentRepository,
    private val userRepository: UserRepository,
    private val chatMapper: ChatMapper,
    private val ragProperties: RagProperties,
    private val conversationLockRegistry: ConversationLockRegistry
) {
    private val log = LoggerFactory.getLogger(ChatSessionService::class.java)

    @Transactional
    fun createConversation(
        userId: UUID,
        request: CreateChatSessionRequest
    ): ChatSessionResponse {
        val requestedIds = resolveRequestedDocumentIds(request)
        val documents = loadAndValidateReadyDocuments(userId, requestedIds)
        val resolvedTitle = resolveCreateTitle(request.title, documents)

        val session = chatSessionRepository.saveAndFlush(
            ChatSession(
                user = userRepository.getReferenceById(userId),
                title = resolvedTitle,
                studyMode = request.studyMode ?: StudyMode.QA
            )
        )
        val sessionId = requireNotNull(session.id) { "Saved ChatSession ID must not be null" }

        val links = documents.map { doc ->
            val docId = requireNotNull(doc.id)
            ChatSessionDocument(
                id = ChatSessionDocumentId(sessionId = sessionId, documentId = docId),
                session = session,
                document = doc
            )
        }
        chatSessionDocumentRepository.saveAll(links)
        chatSessionDocumentRepository.flush()

        log.info("Created conversation id={} userId={} documentCount={}", sessionId, userId, documents.size)
        return chatMapper.toSessionResponse(session = session, linkedDocuments = documents, messageCount = 0L)
    }

    @Transactional(readOnly = true)
    fun listConversations(
        userId: UUID,
        page: Int = DEFAULT_PAGE,
        size: Int = DEFAULT_SIZE,
        keyword: String? = null,
        documentId: UUID? = null,
        sortRaw: String? = null
    ): PageResponse<ChatSessionResponse> {
        validatePagination(page, size)
        val sort = parseSort(sortRaw)
        val escapedKeyword = buildLikePattern(keyword)

        val pageable = PageRequest.of(page, size, sort)
        val sessionPage = chatSessionRepository.searchUserSessions(
            userId = userId,
            escapedKeyword = escapedKeyword,
            documentId = documentId,
            pageable = pageable
        )

        val sessionIds = sessionPage.content.mapNotNull { it.id }
        if (sessionIds.isEmpty()) {
            return PageResponse.from(sessionPage.map { chatMapper.toSessionResponse(it, emptyList(), 0L) })
        }

        val linkedDocsBySessionId = chatSessionDocumentRepository
            .findAllWithDocumentBySessionIdIn(sessionIds)
            .groupBy({ it.session.id!! }, { it.document })

        val messageCountBySessionId = chatMessageRepository
            .countBySessionIds(sessionIds)
            .associate { it.getSessionId() to it.getMessageCount() }

        val mapped = sessionPage.map { session ->
            val sid = session.id!!
            chatMapper.toSessionResponse(
                session = session,
                linkedDocuments = linkedDocsBySessionId[sid].orEmpty(),
                messageCount = messageCountBySessionId[sid] ?: 0L
            )
        }

        return PageResponse.from(mapped)
    }

    @Transactional(readOnly = true)
    fun getConversationDetail(
        userId: UUID,
        conversationId: UUID
    ): ChatSessionResponse {
        val session = chatSessionRepository.findByIdAndUser_Id(conversationId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        val linkedDocuments = chatSessionDocumentRepository
            .findAllWithDocumentBySessionId(conversationId)
            .map { it.document }

        val messageCount = chatMessageRepository.countBySession_Id(conversationId)

        return chatMapper.toSessionResponse(
            session = session,
            linkedDocuments = linkedDocuments,
            messageCount = messageCount
        )
    }

    @Transactional(readOnly = true)
    fun getConversationDocuments(
        userId: UUID,
        conversationId: UUID
    ): List<ConversationDocumentSummary> {
        if (!chatSessionRepository.existsByIdAndUser_Id(conversationId, userId)) {
            throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)
        }

        return chatSessionDocumentRepository
            .findAllWithDocumentBySessionId(conversationId)
            .map { it.document }
            .sortedWith(compareBy<Document>({ it.title.lowercase() }, { it.id.toString() }))
            .map { chatMapper.toDocumentSummary(it) }
    }

    @Transactional
    fun updateConversationDocuments(
        userId: UUID,
        conversationId: UUID,
        request: UpdateConversationDocumentsRequest
    ): List<ConversationDocumentSummary> {
        val requestedIds = validateDocumentIdList(request.documentIds)

        val session = chatSessionRepository.findByIdAndUserIdForUpdate(conversationId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        if (!conversationLockRegistry.tryAcquire(conversationId)) {
            throw BusinessException(
                errorCode = ErrorCode.CONVERSATION_GENERATION_IN_PROGRESS,
                message = "Cannot modify conversation documents while a response is being generated"
            )
        }

        return try {
            val documents = loadAndValidateReadyDocuments(userId, requestedIds)

            chatSessionDocumentRepository.deleteAllBySession_Id(conversationId)
            chatSessionDocumentRepository.flush()

            val newLinks = documents.map { doc ->
                val docId = requireNotNull(doc.id)
                ChatSessionDocument(
                    id = ChatSessionDocumentId(sessionId = conversationId, documentId = docId),
                    session = session,
                    document = doc
                )
            }
            chatSessionDocumentRepository.saveAll(newLinks)
            chatSessionDocumentRepository.flush()

            session.updatedAt = Instant.now()
            chatSessionRepository.saveAndFlush(session)

            log.info("Replaced documents for conversation id={} userId={} newCount={}", conversationId, userId, documents.size)
            documents
                .sortedWith(compareBy<Document>({ it.title.lowercase() }, { it.id.toString() }))
                .map { chatMapper.toDocumentSummary(it) }
        } finally {
            conversationLockRegistry.release(conversationId)
        }
    }

    @Transactional
    fun updateConversation(
        userId: UUID,
        conversationId: UUID,
        request: UpdateChatSessionRequest
    ): ChatSessionResponse {
        val session = chatSessionRepository.findByIdAndUser_Id(conversationId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        if (request.title == null && request.studyMode == null) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("title" to "Title or studyMode must be provided")
            )
        }

        if (request.title != null) {
            val cleanedTitle = sanitizeText(request.title)
            if (cleanedTitle.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not be blank")
                )
            }
            if (cleanedTitle.length > MAX_TITLE_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not exceed $MAX_TITLE_LENGTH characters")
                )
            }
            session.title = cleanedTitle
        }

        if (request.studyMode != null) {
            session.studyMode = request.studyMode
        }

        session.updatedAt = Instant.now()
        val saved = chatSessionRepository.saveAndFlush(session)

        val linkedDocuments = chatSessionDocumentRepository
            .findAllWithDocumentBySessionId(conversationId)
            .map { it.document }
        val messageCount = chatMessageRepository.countBySession_Id(conversationId)

        return chatMapper.toSessionResponse(
            session = saved,
            linkedDocuments = linkedDocuments,
            messageCount = messageCount
        )
    }

    @Transactional
    fun deleteConversation(
        userId: UUID,
        conversationId: UUID
    ) {
        val session = chatSessionRepository.findByIdAndUser_Id(conversationId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_SESSION_NOT_FOUND)

        chatSessionRepository.delete(session)
        chatSessionRepository.flush()

        log.info("Deleted conversation id={} userId={}", conversationId, userId)
    }

    private fun resolveRequestedDocumentIds(request: CreateChatSessionRequest): List<UUID> {
        val combined = mutableListOf<UUID>()
        if (request.documentIds != null) {
            combined.addAll(request.documentIds)
        }
        if (request.documentId != null) {
            if (request.documentIds == null || request.documentId !in combined) {
                combined.add(request.documentId)
            } else {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("documentIds" to "Duplicate document IDs are not allowed")
                )
            }
        }
        return validateDocumentIdList(combined)
    }

    private fun validateDocumentIdList(ids: List<UUID>?): List<UUID> {
        if (ids.isNullOrEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("documentIds" to "At least one document ID is required")
            )
        }
        if (ids.distinct().size != ids.size) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("documentIds" to "Duplicate document IDs are not allowed")
            )
        }
        val maxDocs = ragProperties.maxDocumentsPerConversation
        if (ids.size > maxDocs) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("documentIds" to "A conversation can link at most $maxDocs documents")
            )
        }
        return ids
    }

    private fun loadAndValidateReadyDocuments(userId: UUID, documentIds: List<UUID>): List<Document> {
        val resolved = mutableListOf<Document>()
        for (docId in documentIds) {
            val document = documentRepository.findByIdAndUser_Id(docId, userId)
                ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

            if (document.status != DocumentStatus.READY) {
                throw BusinessException(
                    errorCode = ErrorCode.DOCUMENT_NOT_READY,
                    message = "Document '${document.title}' must be in READY status; current status is '${document.status}'"
                )
            }
            resolved.add(document)
        }
        return resolved
    }

    private fun resolveCreateTitle(rawTitle: String?, documents: List<Document>): String {
        if (!rawTitle.isNullOrBlank()) {
            val cleaned = sanitizeText(rawTitle)
            if (cleaned.length > MAX_TITLE_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not exceed $MAX_TITLE_LENGTH characters")
                )
            }
            if (cleaned.isNotEmpty()) {
                return cleaned
            }
        }

        val firstTitle = sanitizeText(documents.first().title)
        val generated = if (documents.size == 1) {
            firstTitle
        } else {
            val suffix = " (+${documents.size - 1} tài liệu)"
            val maxPrefix = (MAX_TITLE_LENGTH - suffix.length).coerceAtLeast(1)
            "${firstTitle.take(maxPrefix).trimEnd()}$suffix"
        }
        return generated.take(MAX_TITLE_LENGTH).trim().ifEmpty { DEFAULT_CONVERSATION_TITLE }
    }

    private fun validatePagination(page: Int, size: Int) {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_PAGINATION,
                message = "Invalid pagination parameters: page must be >= 0 and size must be between 1 and $MAX_PAGE_SIZE"
            )
        }
    }

    private fun parseSort(sortRaw: String?): Sort {
        val effective = sortRaw?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_SORT
        val parts = effective.split(",")
        if (parts.size > 2) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort parameter '$effective'. Expected format: field,(asc|desc)"
            )
        }

        val field = parts[0].trim()
        if (field !in ALLOWED_SORT_FIELDS) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort field '$field'. Allowed fields: ${ALLOWED_SORT_FIELDS.joinToString(", ")}"
            )
        }

        val direction = if (parts.size == 2) {
            when (parts[1].trim().lowercase()) {
                "asc" -> Sort.Direction.ASC
                "desc" -> Sort.Direction.DESC
                else -> throw BusinessException(
                    errorCode = ErrorCode.INVALID_SORT_FIELD,
                    message = "Invalid sort direction '${parts[1].trim()}'. Allowed values: asc, desc"
                )
            }
        } else {
            Sort.Direction.DESC
        }

        return Sort.by(
            Sort.Order(direction, field),
            Sort.Order(direction, "id")
        )
    }

    private fun buildLikePattern(keyword: String?): String? {
        val trimmed = keyword?.trim()
        if (trimmed.isNullOrEmpty()) return null
        val escaped = trimmed
            .lowercase()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }

    private fun sanitizeText(raw: String): String =
        raw.filter { ch -> ch >= ' ' && ch != '\u007F' }.trim()

    companion object {
        const val DEFAULT_PAGE = 0
        const val DEFAULT_SIZE = 20
        const val MAX_PAGE_SIZE = 100
        const val DEFAULT_SORT = "updatedAt,desc"
        const val MAX_TITLE_LENGTH = 255
        const val DEFAULT_CONVERSATION_TITLE = "Cuộc trò chuyện mới"

        private val ALLOWED_SORT_FIELDS = setOf("updatedAt", "createdAt", "title")
    }
}
