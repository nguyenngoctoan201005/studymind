package com.studymind.backend.document.repository

import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.util.UUID

interface SubjectDocumentCount {
    fun getSubjectId(): UUID
    fun getDocumentCount(): Long
}

interface DocumentRepository :
    JpaRepository<Document, UUID> {
    fun findByIdAndUser_Id(
        id: UUID,
        userId: UUID
    ): Document?

    @Query(
        value = """
        SELECT d
        FROM Document d
        LEFT JOIN FETCH d.subject
        WHERE d.id = :id
          AND d.user.id = :userId
        """
    )
    fun findDetailByIdAndUserId(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID
    ): Document?

    @Query(
        value = """
        SELECT d
        FROM Document d
        LEFT JOIN FETCH d.subject
        WHERE d.user.id = :userId
          AND (:status IS NULL OR d.status = :status)
          AND (:subjectId IS NULL OR d.subject.id = :subjectId)
          AND (:uncategorizedOnly = false OR d.subject IS NULL)
          AND (
              :escapedKeyword IS NULL
              OR LOWER(d.title) LIKE :escapedKeyword ESCAPE '\'
              OR LOWER(d.fileName) LIKE :escapedKeyword ESCAPE '\'
          )
        """,
        countQuery = """
        SELECT COUNT(d)
        FROM Document d
        WHERE d.user.id = :userId
          AND (:status IS NULL OR d.status = :status)
          AND (:subjectId IS NULL OR d.subject.id = :subjectId)
          AND (:uncategorizedOnly = false OR d.subject IS NULL)
          AND (
              :escapedKeyword IS NULL
              OR LOWER(d.title) LIKE :escapedKeyword ESCAPE '\'
              OR LOWER(d.fileName) LIKE :escapedKeyword ESCAPE '\'
          )
        """
    )
    fun searchUserDocuments(
        @Param("userId") userId: UUID,
        @Param("status") status: DocumentStatus?,
        @Param("subjectId") subjectId: UUID?,
        @Param("uncategorizedOnly") uncategorizedOnly: Boolean,
        @Param("escapedKeyword") escapedKeyword: String?,
        pageable: Pageable
    ): Page<Document>

    fun countByUser_IdAndSubject_Id(
        userId: UUID,
        subjectId: UUID
    ): Long

    @Query(
        """
        SELECT d.subject.id AS subjectId, COUNT(d) AS documentCount
        FROM Document d
        WHERE d.user.id = :userId
          AND d.subject.id IN :subjectIds
        GROUP BY d.subject.id
        """
    )
    fun countByUserIdAndSubjectIdIn(
        @Param("userId") userId: UUID,
        @Param("subjectIds") subjectIds: Collection<UUID>
    ): List<SubjectDocumentCount>

    fun findAllByUser_Id(
        userId: UUID,
        pageable: Pageable
    ): Page<Document>

    fun findAllByUser_IdAndSubject_Id(
        userId: UUID,
        subjectId: UUID,
        pageable: Pageable
    ): Page<Document>

    fun findAllByUser_IdAndSubjectIsNull(
        userId: UUID,
        pageable: Pageable
    ): Page<Document>

    fun findAllByUser_IdAndStatus(
        userId: UUID,
        status: DocumentStatus,
        pageable: Pageable
    ): Page<Document>

    fun findAllByUser_IdAndTitleContainingIgnoreCase(
        userId: UUID,
        title: String,
        pageable: Pageable
    ): Page<Document>

    fun findAllByIdInAndUser_IdAndStatus(
        ids: Collection<UUID>,
        userId: UUID,
        status: DocumentStatus
    ): List<Document>

    fun findAllByUser_IdAndSubject_IdAndStatusOrderByCreatedAtDesc(
        userId: UUID,
        subjectId: UUID,
        status: DocumentStatus
    ): List<Document>

    fun existsByIdAndUser_Id(
        id: UUID,
        userId: UUID
    ): Boolean

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
        """
        SELECT d
        FROM Document d
        WHERE d.id = :id
          AND d.user.id = :userId
        """
    )
    fun findByIdAndUserIdForUpdate(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID
    ): Document?

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE Document d
        SET d.status = com.studymind.backend.document.enums.DocumentStatus.PROCESSING,
            d.errorMessage = NULL,
            d.processedAt = NULL,
            d.totalChunks = 0,
            d.updatedAt = :updatedAt
        WHERE d.id = :id
          AND d.user.id = :userId
          AND d.status = com.studymind.backend.document.enums.DocumentStatus.UPLOADED
        """
    )
    fun claimUploadedForProcessing(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID,
        @Param("updatedAt") updatedAt: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE Document d
        SET d.status = com.studymind.backend.document.enums.DocumentStatus.PROCESSING,
            d.processingVersion = d.processingVersion + 1,
            d.errorMessage = NULL,
            d.processedAt = NULL,
            d.totalChunks = 0,
            d.updatedAt = :updatedAt
        WHERE d.id = :id
          AND d.user.id = :userId
          AND d.status = com.studymind.backend.document.enums.DocumentStatus.FAILED
        """
    )
    fun claimFailedForRetry(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID,
        @Param("updatedAt") updatedAt: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE Document d
        SET d.status = com.studymind.backend.document.enums.DocumentStatus.READY,
            d.totalPages = :totalPages,
            d.totalChunks = :totalChunks,
            d.processedAt = :processedAt,
            d.errorMessage = NULL,
            d.updatedAt = :processedAt
        WHERE d.id = :id
          AND d.status = com.studymind.backend.document.enums.DocumentStatus.PROCESSING
          AND d.processingVersion = :expectedVersion
        """
    )
    fun markReadyIfVersionMatches(
        @Param("id") id: UUID,
        @Param("expectedVersion") expectedVersion: Int,
        @Param("totalPages") totalPages: Int,
        @Param("totalChunks") totalChunks: Int,
        @Param("processedAt") processedAt: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE Document d
        SET d.status = com.studymind.backend.document.enums.DocumentStatus.FAILED,
            d.errorMessage = :errorMessage,
            d.totalChunks = 0,
            d.processedAt = NULL,
            d.updatedAt = :updatedAt
        WHERE d.id = :id
          AND d.status = com.studymind.backend.document.enums.DocumentStatus.PROCESSING
          AND d.processingVersion = :expectedVersion
        """
    )
    fun markFailedIfVersionMatches(
        @Param("id") id: UUID,
        @Param("expectedVersion") expectedVersion: Int,
        @Param("errorMessage") errorMessage: String,
        @Param("updatedAt") updatedAt: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE Document d
        SET d.status = :targetStatus,
            d.processingVersion = :restoredVersion,
            d.errorMessage = :errorMessage,
            d.totalChunks = 0,
            d.processedAt = NULL,
            d.updatedAt = :updatedAt
        WHERE d.id = :id
          AND d.status = com.studymind.backend.document.enums.DocumentStatus.PROCESSING
          AND d.processingVersion = :expectedVersion
        """
    )
    fun revertProcessingClaim(
        @Param("id") id: UUID,
        @Param("expectedVersion") expectedVersion: Int,
        @Param("targetStatus") targetStatus: DocumentStatus,
        @Param("restoredVersion") restoredVersion: Int,
        @Param("errorMessage") errorMessage: String?,
        @Param("updatedAt") updatedAt: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE Document d
        SET d.status = com.studymind.backend.document.enums.DocumentStatus.FAILED,
            d.errorMessage = :errorMessage,
            d.totalChunks = 0,
            d.processedAt = NULL,
            d.updatedAt = :updatedAt
        WHERE d.id = :id
        """
    )
    fun markFailedAfterDeleteRollback(
        @Param("id") id: UUID,
        @Param("errorMessage") errorMessage: String,
        @Param("updatedAt") updatedAt: Instant
    ): Int

    fun existsByIdAndStatusAndProcessingVersion(
        id: UUID,
        status: DocumentStatus,
        processingVersion: Int
    ): Boolean

    @Query(
        """
        SELECT d
        FROM Document d
        JOIN FETCH d.user
        WHERE d.status = :status
        ORDER BY d.createdAt ASC
        """
    )
    fun findAllWithUserByStatus(
        @Param("status") status: DocumentStatus
    ): List<Document>

    @Query(
        """
        SELECT d
        FROM Document d
        LEFT JOIN FETCH d.subject
        WHERE d.user.id = :userId
        ORDER BY d.updatedAt DESC
        """
    )
    fun findAllWithSubjectByUserId(
        @Param("userId") userId: UUID
    ): List<Document>

}
