
package com.studymind.backend.chat.repository

import com.studymind.backend.chat.entity.ChatSessionDocument
import com.studymind.backend.chat.entity.ChatSessionDocumentId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface ChatSessionDocumentRepository :
    JpaRepository<
        ChatSessionDocument,
        ChatSessionDocumentId
    > {
    fun findAllBySession_Id(
        sessionId: UUID
    ): List<ChatSessionDocument>

    fun findAllByDocument_Id(
        documentId: UUID
    ): List<ChatSessionDocument>

    fun existsBySession_IdAndDocument_Id(
        sessionId: UUID,
        documentId: UUID
    ): Boolean

    fun deleteAllBySession_Id(
        sessionId: UUID
    ): Long

    @Query(
        """
        SELECT csd
        FROM ChatSessionDocument csd
        JOIN FETCH csd.document
        WHERE csd.session.id = :sessionId
        """
    )
    fun findAllWithDocumentBySessionId(
        @Param("sessionId") sessionId: UUID
    ): List<ChatSessionDocument>

    @Query(
        """
        SELECT csd
        FROM ChatSessionDocument csd
        JOIN FETCH csd.document
        WHERE csd.session.id IN :sessionIds
        """
    )
    fun findAllWithDocumentBySessionIdIn(
        @Param("sessionIds") sessionIds: Collection<UUID>
    ): List<ChatSessionDocument>

}
