
package com.studymind.backend.chat.repository

import com.studymind.backend.chat.entity.ChatSession
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface ChatSessionRepository :
    JpaRepository<ChatSession, UUID> {
    fun findByIdAndUser_Id(
        id: UUID,
        userId: UUID
    ): ChatSession?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
        """
        SELECT s
        FROM ChatSession s
        WHERE s.id = :id
          AND s.user.id = :userId
        """
    )
    fun findByIdAndUserIdForUpdate(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID
    ): ChatSession?

    fun findAllByUser_IdOrderByUpdatedAtDesc(
        userId: UUID,
        pageable: Pageable
    ): Page<ChatSession>

    fun existsByIdAndUser_Id(
        id: UUID,
        userId: UUID
    ): Boolean

    @Query(
        value = """
        SELECT s
        FROM ChatSession s
        WHERE s.user.id = :userId
          AND (:escapedKeyword IS NULL OR LOWER(s.title) LIKE :escapedKeyword ESCAPE '\')
          AND (
              :documentId IS NULL
              OR EXISTS (
                  SELECT 1
                  FROM ChatSessionDocument csd
                  WHERE csd.session.id = s.id
                    AND csd.document.id = :documentId
              )
          )
        """,
        countQuery = """
        SELECT COUNT(s)
        FROM ChatSession s
        WHERE s.user.id = :userId
          AND (:escapedKeyword IS NULL OR LOWER(s.title) LIKE :escapedKeyword ESCAPE '\')
          AND (
              :documentId IS NULL
              OR EXISTS (
                  SELECT 1
                  FROM ChatSessionDocument csd
                  WHERE csd.session.id = s.id
                    AND csd.document.id = :documentId
              )
          )
        """
    )
    fun searchUserSessions(
        @Param("userId") userId: UUID,
        @Param("escapedKeyword") escapedKeyword: String?,
        @Param("documentId") documentId: UUID?,
        pageable: Pageable
    ): Page<ChatSession>

}
