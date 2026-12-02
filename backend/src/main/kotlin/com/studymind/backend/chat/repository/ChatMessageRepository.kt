
package com.studymind.backend.chat.repository

import com.studymind.backend.chat.entity.ChatMessage
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface SessionMessageCount {
    fun getSessionId(): UUID
    fun getMessageCount(): Long
}

interface ChatMessageRepository :
    JpaRepository<ChatMessage, UUID> {
    fun findAllBySession_IdOrderByMessageOrderAsc(
        sessionId: UUID,
        pageable: Pageable
    ): Page<ChatMessage>

    fun findAllBySession_IdOrderByMessageOrderDesc(
        sessionId: UUID,
        pageable: Pageable
    ): Page<ChatMessage>

    fun findFirstBySession_IdOrderByMessageOrderDesc(
        sessionId: UUID
    ): ChatMessage?

    fun countBySession_Id(
        sessionId: UUID
    ): Long

    @Query(
        """
        SELECT m.session.id AS sessionId, COUNT(m) AS messageCount
        FROM ChatMessage m
        WHERE m.session.id IN :sessionIds
        GROUP BY m.session.id
        """
    )
    fun countBySessionIds(
        @Param("sessionIds") sessionIds: Collection<UUID>
    ): List<SessionMessageCount>

    @Query(
        """
        SELECT m
        FROM ChatMessage m
        JOIN FETCH m.session s
        WHERE m.id = :messageId
          AND s.user.id = :userId
        """
    )
    fun findByIdAndUserId(
        @Param("messageId") messageId: UUID,
        @Param("userId") userId: UUID
    ): ChatMessage?

    @Query(
        """
        SELECT m
        FROM ChatMessage m
        WHERE m.session.id = :sessionId
          AND m.messageOrder < :beforeOrder
        ORDER BY m.messageOrder DESC
        """
    )
    fun findRecentBeforeOrder(
        @Param("sessionId") sessionId: UUID,
        @Param("beforeOrder") beforeOrder: Int,
        pageable: Pageable
    ): List<ChatMessage>

    fun findFirstBySession_IdAndRoleAndMessageOrderLessThanOrderByMessageOrderDesc(
        sessionId: UUID,
        role: com.studymind.backend.chat.enums.MessageRole,
        messageOrder: Int
    ): ChatMessage?

}
