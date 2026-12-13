package com.studymind.backend.flashcard.repository

import com.studymind.backend.flashcard.entity.FlashcardDeck
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface FlashcardDeckRepository : JpaRepository<FlashcardDeck, UUID> {
    fun findByIdAndUser_Id(id: UUID, userId: UUID): FlashcardDeck?

    fun findFirstByUser_IdAndDocument_IdOrderByUpdatedAtDesc(userId: UUID, documentId: UUID): FlashcardDeck?

    @Query(
        value = """
        SELECT d
        FROM FlashcardDeck d
        LEFT JOIN FETCH d.document
        LEFT JOIN FETCH d.subject
        WHERE d.user.id = :userId
          AND (:documentId IS NULL OR d.document.id = :documentId)
          AND (:subjectId IS NULL OR d.subject.id = :subjectId)
        """,
        countQuery = """
        SELECT COUNT(d)
        FROM FlashcardDeck d
        WHERE d.user.id = :userId
          AND (:documentId IS NULL OR d.document.id = :documentId)
          AND (:subjectId IS NULL OR d.subject.id = :subjectId)
        """
    )
    fun searchUserDecks(
        @Param("userId") userId: UUID,
        @Param("documentId") documentId: UUID?,
        @Param("subjectId") subjectId: UUID?,
        pageable: Pageable
    ): Page<FlashcardDeck>
}
