package com.studymind.backend.quiz.repository

import com.studymind.backend.quiz.entity.Quiz
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface QuizRepository : JpaRepository<Quiz, UUID> {
    fun findByIdAndUser_Id(id: UUID, userId: UUID): Quiz?

    @Query(
        value = """
        SELECT q
        FROM Quiz q
        LEFT JOIN FETCH q.document
        LEFT JOIN FETCH q.subject
        WHERE q.user.id = :userId
          AND (:documentId IS NULL OR q.document.id = :documentId)
          AND (:subjectId IS NULL OR q.subject.id = :subjectId)
        """,
        countQuery = """
        SELECT COUNT(q)
        FROM Quiz q
        WHERE q.user.id = :userId
          AND (:documentId IS NULL OR q.document.id = :documentId)
          AND (:subjectId IS NULL OR q.subject.id = :subjectId)
        """
    )
    fun searchUserQuizzes(
        @Param("userId") userId: UUID,
        @Param("documentId") documentId: UUID?,
        @Param("subjectId") subjectId: UUID?,
        pageable: Pageable
    ): Page<Quiz>
}
