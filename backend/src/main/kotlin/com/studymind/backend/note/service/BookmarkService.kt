package com.studymind.backend.note.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.note.dto.BookmarkResponse
import com.studymind.backend.note.dto.UpsertBookmarkRequest
import com.studymind.backend.note.entity.DocumentBookmark
import com.studymind.backend.note.repository.DocumentBookmarkRepository
import com.studymind.backend.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

data class BookmarkUpsertOutcome(
    val response: BookmarkResponse,
    val created: Boolean
)

@Service
class BookmarkService(
    private val bookmarkRepository: DocumentBookmarkRepository,
    private val documentRepository: DocumentRepository,
    private val userRepository: UserRepository
) {

    @Transactional(readOnly = true)
    fun listBookmarks(userId: UUID, documentId: UUID): List<BookmarkResponse> {
        verifyOwnedDocument(userId, documentId)
        return bookmarkRepository
            .findAllByUser_IdAndDocument_IdOrderByPageNumberAsc(userId, documentId)
            .map(::toResponse)
    }

    @Transactional
    fun upsertBookmark(
        userId: UUID,
        documentId: UUID,
        request: UpsertBookmarkRequest
    ): BookmarkUpsertOutcome {
        val document = verifyOwnedDocument(userId, documentId)
        val totalPages = document.totalPages
        if (request.pageNumber < 1) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("pageNumber" to "pageNumber must be at least 1")
            )
        }
        if (totalPages != null && totalPages > 0 && request.pageNumber > totalPages) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("pageNumber" to "pageNumber must not exceed totalPages ($totalPages)")
            )
        }

        val normalizedLabel = request.label?.trim()?.ifEmpty { null }
        val existing = bookmarkRepository.findByUser_IdAndDocument_IdAndPageNumber(
            userId = userId,
            documentId = documentId,
            pageNumber = request.pageNumber
        )
        if (existing != null) {
            existing.label = normalizedLabel
            val updated = bookmarkRepository.saveAndFlush(existing)
            return BookmarkUpsertOutcome(response = toResponse(updated), created = false)
        }

        val created = bookmarkRepository.saveAndFlush(
            DocumentBookmark(
                user = userRepository.getReferenceById(userId),
                document = document,
                pageNumber = request.pageNumber,
                label = normalizedLabel
            )
        )
        return BookmarkUpsertOutcome(response = toResponse(created), created = true)
    }

    @Transactional
    fun deleteBookmark(userId: UUID, documentId: UUID, bookmarkId: UUID) {
        verifyOwnedDocument(userId, documentId)
        val bookmark = bookmarkRepository.findByIdAndUser_IdAndDocument_Id(bookmarkId, userId, documentId)
            ?: throw BusinessException(ErrorCode.BOOKMARK_NOT_FOUND)
        bookmarkRepository.delete(bookmark)
        bookmarkRepository.flush()
    }

    @Transactional
    fun deleteBookmarkByPage(userId: UUID, documentId: UUID, pageNumber: Int) {
        verifyOwnedDocument(userId, documentId)
        val bookmark = bookmarkRepository.findByUser_IdAndDocument_IdAndPageNumber(userId, documentId, pageNumber)
            ?: throw BusinessException(ErrorCode.BOOKMARK_NOT_FOUND)
        bookmarkRepository.delete(bookmark)
        bookmarkRepository.flush()
    }

    private fun verifyOwnedDocument(userId: UUID, documentId: UUID) =
        documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

    private fun toResponse(bookmark: DocumentBookmark): BookmarkResponse = BookmarkResponse(
        id = requireNotNull(bookmark.id),
        documentId = requireNotNull(bookmark.document.id),
        pageNumber = bookmark.pageNumber,
        label = bookmark.label,
        createdAt = bookmark.createdAt ?: Instant.now()
    )
}
