package com.studymind.backend.quiz.repository

import com.studymind.backend.quiz.entity.QuizAttempt
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface QuizAttemptStats {
    fun getQuizId(): UUID
    fun getAttemptCount(): Long
    fun getBestScore(): Double?
}

interface SubjectQuizStats {
    fun getSubjectId(): UUID
    fun getCompletedAttempts(): Long
    fun getAvgScore(): Double?
}

interface QuizAttemptRepository : JpaRepository<QuizAttempt, UUID> {
    fun findByIdAndUser_Id(id: UUID, userId: UUID): QuizAttempt?

    fun findAllByQuiz_IdAndUser_IdOrderByStartedAtDesc(quizId: UUID, userId: UUID): List<QuizAttempt>

    @Query(
        """
        SELECT a.quiz.id AS quizId,
               COUNT(a) AS attemptCount,
               MAX(CASE WHEN a.status = com.studymind.backend.quiz.enums.QuizAttemptStatus.COMPLETED THEN a.score ELSE NULL END) AS bestScore
        FROM QuizAttempt a
        WHERE a.user.id = :userId
          AND a.quiz.id IN :quizIds
        GROUP BY a.quiz.id
        """
    )
    fun summarizeByQuizIds(
        @Param("userId") userId: UUID,
        @Param("quizIds") quizIds: Collection<UUID>
    ): List<QuizAttemptStats>

    @Query(
        """
        SELECT a.quiz.subject.id AS subjectId,
               COUNT(a) AS completedAttempts,
               AVG(a.score) AS avgScore
        FROM QuizAttempt a
        WHERE a.user.id = :userId
          AND a.status = com.studymind.backend.quiz.enums.QuizAttemptStatus.COMPLETED
          AND a.quiz.subject IS NOT NULL
        GROUP BY a.quiz.subject.id
        """
    )
    fun summarizeCompletedBySubject(
        @Param("userId") userId: UUID
    ): List<SubjectQuizStats>
}
