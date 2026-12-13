package com.studymind.backend.flashcard.repository

import com.studymind.backend.flashcard.entity.Flashcard
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.util.UUID

interface DeckCardCountStats {
    fun getDeckId(): UUID
    fun getTotalCards(): Long
    fun getDueCards(): Long
    fun getMasteredCards(): Long
}

interface SubjectCardCountStats {
    fun getSubjectId(): UUID
    fun getTotalCards(): Long
    fun getDueCards(): Long
    fun getMasteredCards(): Long
}

interface FlashcardRepository : JpaRepository<Flashcard, UUID> {
    @Query(
        """
        SELECT c
        FROM Flashcard c
        JOIN FETCH c.deck d
        LEFT JOIN FETCH c.sourceDocument
        WHERE c.id = :id
          AND d.user.id = :userId
        """
    )
    fun findByIdAndUserId(
        @Param("id") id: UUID,
        @Param("userId") userId: UUID
    ): Flashcard?

    @Query(
        """
        SELECT c
        FROM Flashcard c
        LEFT JOIN FETCH c.sourceDocument
        WHERE c.deck.id = :deckId
        ORDER BY c.createdAt ASC
        """
    )
    fun findAllByDeckIdOrderByCreatedAtAsc(@Param("deckId") deckId: UUID): List<Flashcard>

    @Query(
        """
        SELECT c.deck.id AS deckId,
               COUNT(c) AS totalCards,
               SUM(CASE WHEN c.nextReviewAt <= :now THEN 1 ELSE 0 END) AS dueCards,
               SUM(CASE WHEN c.repetitions >= 3 AND c.intervalDays >= 7 THEN 1 ELSE 0 END) AS masteredCards
        FROM Flashcard c
        WHERE c.deck.id IN :deckIds
        GROUP BY c.deck.id
        """
    )
    fun countStatsByDeckIds(
        @Param("deckIds") deckIds: Collection<UUID>,
        @Param("now") now: Instant
    ): List<DeckCardCountStats>

    @Query(
        """
        SELECT c
        FROM Flashcard c
        JOIN FETCH c.deck d
        LEFT JOIN FETCH c.sourceDocument
        WHERE d.user.id = :userId
          AND c.nextReviewAt <= :now
          AND (:deckId IS NULL OR d.id = :deckId)
          AND (:subjectId IS NULL OR d.subject.id = :subjectId)
          AND (:documentId IS NULL OR d.document.id = :documentId OR c.sourceDocument.id = :documentId)
        ORDER BY c.nextReviewAt ASC, c.createdAt ASC
        """
    )
    fun findDueCards(
        @Param("userId") userId: UUID,
        @Param("now") now: Instant,
        @Param("deckId") deckId: UUID?,
        @Param("subjectId") subjectId: UUID?,
        @Param("documentId") documentId: UUID?,
        pageable: Pageable
    ): List<Flashcard>

    @Query(
        """
        SELECT COUNT(c)
        FROM Flashcard c
        JOIN c.deck d
        WHERE d.user.id = :userId
          AND c.nextReviewAt <= :now
          AND (:deckId IS NULL OR d.id = :deckId)
          AND (:subjectId IS NULL OR d.subject.id = :subjectId)
          AND (:documentId IS NULL OR d.document.id = :documentId OR c.sourceDocument.id = :documentId)
        """
    )
    fun countDueCards(
        @Param("userId") userId: UUID,
        @Param("now") now: Instant,
        @Param("deckId") deckId: UUID?,
        @Param("subjectId") subjectId: UUID?,
        @Param("documentId") documentId: UUID?
    ): Long

    @Query(
        """
        SELECT d.subject.id AS subjectId,
               COUNT(c) AS totalCards,
               SUM(CASE WHEN c.nextReviewAt <= :now THEN 1 ELSE 0 END) AS dueCards,
               SUM(CASE WHEN c.repetitions >= 3 AND c.intervalDays >= 7 THEN 1 ELSE 0 END) AS masteredCards
        FROM Flashcard c
        JOIN c.deck d
        WHERE d.user.id = :userId
          AND d.subject IS NOT NULL
        GROUP BY d.subject.id
        """
    )
    fun countStatsBySubject(
        @Param("userId") userId: UUID,
        @Param("now") now: Instant
    ): List<SubjectCardCountStats>
}
