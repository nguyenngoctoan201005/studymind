package com.studymind.backend.quiz.repository

import com.studymind.backend.quiz.entity.QuizAttemptAnswer
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface QuizAttemptAnswerRepository : JpaRepository<QuizAttemptAnswer, UUID> {
    @Query(
        """
        SELECT a
        FROM QuizAttemptAnswer a
        JOIN FETCH a.question q
        LEFT JOIN FETCH q.sourceDocument
        WHERE a.attempt.id = :attemptId
        ORDER BY q.questionOrder ASC
        """
    )
    fun findAllWithQuestionByAttemptId(@Param("attemptId") attemptId: UUID): List<QuizAttemptAnswer>

    @Query(
        """
        SELECT a
        FROM QuizAttemptAnswer a
        JOIN FETCH a.question q
        JOIN FETCH q.quiz quiz
        LEFT JOIN FETCH q.sourceDocument
        WHERE a.attempt.user.id = :userId
          AND a.attempt.status = com.studymind.backend.quiz.enums.QuizAttemptStatus.COMPLETED
          AND (:documentId IS NULL OR q.sourceDocument.id = :documentId OR quiz.document.id = :documentId)
          AND (:subjectId IS NULL OR quiz.subject.id = :subjectId)
        ORDER BY a.answeredAt DESC
        """
    )
    fun findCompletedAnswersForUser(
        @Param("userId") userId: UUID,
        @Param("documentId") documentId: UUID?,
        @Param("subjectId") subjectId: UUID?
    ): List<QuizAttemptAnswer>
}
