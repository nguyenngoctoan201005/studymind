package com.studymind.backend.note.service

import com.studymind.backend.ai.rag.RagService
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.note.dto.CreateNoteFromMessageRequest
import com.studymind.backend.note.dto.CreateStudyNoteRequest
import com.studymind.backend.note.dto.StudyNoteResponse
import com.studymind.backend.note.dto.UpdateStudyNoteRequest
import com.studymind.backend.note.entity.StudyNote
import com.studymind.backend.note.enums.NoteColorTag
import com.studymind.backend.note.repository.StudyNoteRepository
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class StudyNoteService(
    private val noteRepository: StudyNoteRepository,
    private val documentRepository: DocumentRepository,
    private val subjectRepository: SubjectRepository,
    private val userRepository: UserRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val messageSourceRepository: MessageSourceRepository
) {

    @Transactional(readOnly = true)
    fun listNotes(
        userId: UUID,
        documentId: UUID? = null,
        subjectId: UUID? = null,
        colorTagRaw: String? = null,
        query: String? = null,
        page: Int = 0,
        size: Int = 20
    ): PageResponse<StudyNoteResponse> {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(ErrorCode.INVALID_PAGINATION)
        }
        val colorTag = parseColorTag(colorTagRaw)
        val escapedKeyword = buildLikePattern(query)
        val pageable = PageRequest.of(
            page,
            size,
            Sort.by(
                Sort.Order.desc("isPinned"),
                Sort.Order.desc("updatedAt"),
                Sort.Order.desc("id")
            )
        )
        val resultPage = noteRepository.searchUserNotes(
            userId = userId,
            documentId = documentId,
            subjectId = subjectId,
            colorTag = colorTag,
            escapedKeyword = escapedKeyword,
            pageable = pageable
        )
        return PageResponse.from(resultPage.map(::toResponse))
    }

    @Transactional(readOnly = true)
    fun getNoteDetail(userId: UUID, noteId: UUID): StudyNoteResponse {
        val note = noteRepository.findDetailByIdAndUserId(noteId, userId)
            ?: throw BusinessException(ErrorCode.NOTE_NOT_FOUND)
        return toResponse(note)
    }

    @Transactional
    fun createNote(userId: UUID, request: CreateStudyNoteRequest): StudyNoteResponse {
        val cleanTitle = request.title.trim()
        val cleanContent = request.content.trim()
        validateTitleAndContent(cleanTitle, cleanContent)

        val doc = request.documentId?.let {
            documentRepository.findDetailByIdAndUserId(it, userId)
                ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
        }
        val subject = request.subjectId?.let {
            subjectRepository.findByIdAndUser_Id(it, userId)
                ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)
        } ?: doc?.subject

        val sourceMessage = request.messageId?.let {
            chatMessageRepository.findByIdAndUserId(it, userId)
                ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)
        }

        if (request.pageNumber != null && request.pageNumber < 1) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("pageNumber" to "pageNumber must be at least 1")
            )
        }

        val saved = noteRepository.saveAndFlush(
            StudyNote(
                user = userRepository.getReferenceById(userId),
                subject = subject,
                document = doc,
                pageNumber = request.pageNumber,
                sourceMessage = sourceMessage,
                title = cleanTitle,
                content = cleanContent,
                colorTag = request.colorTag,
                isPinned = request.isPinned
            )
        )
        return toResponse(saved)
    }

    @Transactional
    fun createNoteFromMessage(
        userId: UUID,
        request: CreateNoteFromMessageRequest
    ): StudyNoteResponse {
        val message = chatMessageRepository.findByIdAndUserId(request.messageId, userId)
            ?: throw BusinessException(ErrorCode.CHAT_MESSAGE_NOT_FOUND)

        if (message.role != MessageRole.ASSISTANT) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Notes can only be saved directly from ASSISTANT messages"
            )
        }

        val sessionId = requireNotNull(message.session.id)
        val precedingUser = chatMessageRepository
            .findFirstBySession_IdAndRoleAndMessageOrderLessThanOrderByMessageOrderDesc(
                sessionId = sessionId,
                role = MessageRole.USER,
                messageOrder = message.messageOrder
            )

        val sources = messageSourceRepository
            .findAllByMessage_IdOrderBySourceOrderAsc(request.messageId)
        if (sources.isEmpty() || RagService.isInsufficientContextAnswer(message.content)) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Cannot save a study note from an answer that is not grounded in the document"
            )
        }
        val firstSource = sources.firstOrNull()
        val linkedDoc = firstSource?.document?.id?.let {
            documentRepository.findDetailByIdAndUserId(it, userId)
        }

        val resolvedTitle = request.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: precedingUser?.content?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TITLE_LENGTH)
            ?: "Ghi chú từ: ${message.session.title}".take(MAX_TITLE_LENGTH)

        val noteContent = buildString {
            if (!precedingUser?.content.isNullOrBlank()) {
                append("> **Câu hỏi:** ")
                appendLine(precedingUser.content.trim())
                appendLine()
            }
            append(message.content.trim())
        }.take(MAX_CONTENT_LENGTH)

        val saved = noteRepository.saveAndFlush(
            StudyNote(
                user = userRepository.getReferenceById(userId),
                subject = linkedDoc?.subject,
                document = linkedDoc,
                pageNumber = firstSource?.pageNumber,
                sourceMessage = message,
                title = resolvedTitle,
                content = noteContent,
                colorTag = request.colorTag,
                isPinned = false
            )
        )
        return toResponse(saved)
    }

    @Transactional
    fun updateNote(
        userId: UUID,
        noteId: UUID,
        request: UpdateStudyNoteRequest
    ): StudyNoteResponse {
        val note = noteRepository.findDetailByIdAndUserId(noteId, userId)
            ?: throw BusinessException(ErrorCode.NOTE_NOT_FOUND)

        if (request.title != null) {
            val clean = request.title.trim()
            if (clean.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not be blank")
                )
            }
            if (clean.length > MAX_TITLE_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not exceed $MAX_TITLE_LENGTH characters")
                )
            }
            note.title = clean
        }

        if (request.content != null) {
            val clean = request.content.trim()
            if (clean.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("content" to "Content must not be blank")
                )
            }
            if (clean.length > MAX_CONTENT_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("content" to "Content must not exceed $MAX_CONTENT_LENGTH characters")
                )
            }
            note.content = clean
        }

        if (request.colorTag != null) {
            note.colorTag = request.colorTag
        }
        if (request.isPinned != null) {
            note.isPinned = request.isPinned
        }
        if (request.pageNumber != null) {
            if (request.pageNumber < 1) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("pageNumber" to "pageNumber must be at least 1")
                )
            }
            note.pageNumber = request.pageNumber
        }
        if (request.subjectId != null) {
            val subject = subjectRepository.findByIdAndUser_Id(request.subjectId, userId)
                ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)
            note.subject = subject
        }

        note.updatedAt = Instant.now()
        val saved = noteRepository.saveAndFlush(note)
        return toResponse(saved)
    }

    @Transactional
    fun deleteNote(userId: UUID, noteId: UUID) {
        val note = noteRepository.findDetailByIdAndUserId(noteId, userId)
            ?: throw BusinessException(ErrorCode.NOTE_NOT_FOUND)
        noteRepository.delete(note)
        noteRepository.flush()
    }

    private fun validateTitleAndContent(title: String, content: String) {
        val errors = mutableMapOf<String, String>()
        if (title.isEmpty()) errors["title"] = "Title must not be blank"
        if (title.length > MAX_TITLE_LENGTH) errors["title"] = "Title must not exceed $MAX_TITLE_LENGTH characters"
        if (content.isEmpty()) errors["content"] = "Content must not be blank"
        if (content.length > MAX_CONTENT_LENGTH) errors["content"] = "Content must not exceed $MAX_CONTENT_LENGTH characters"
        if (errors.isNotEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = errors
            )
        }
    }

    private fun parseColorTag(raw: String?): NoteColorTag? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim().uppercase()
        return NoteColorTag.entries.firstOrNull { it.name == normalized }
            ?: throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("colorTag" to "Invalid colorTag '$raw'")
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

    private fun toResponse(note: StudyNote): StudyNoteResponse {
        val now = Instant.now()
        return StudyNoteResponse(
            id = requireNotNull(note.id),
            subjectId = note.subject?.id,
            subjectName = note.subject?.name,
            documentId = note.document?.id,
            documentTitle = note.document?.title,
            pageNumber = note.pageNumber,
            sourceMessageId = note.sourceMessage?.id,
            title = note.title,
            content = note.content,
            colorTag = note.colorTag,
            isPinned = note.isPinned,
            createdAt = note.createdAt ?: now,
            updatedAt = note.updatedAt ?: now
        )
    }

    companion object {
        private const val MAX_PAGE_SIZE = 100
        private const val MAX_TITLE_LENGTH = 200
        private const val MAX_CONTENT_LENGTH = 20_000
    }
}
