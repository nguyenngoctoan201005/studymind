package com.studymind.backend.quiz.repository

import com.studymind.backend.quiz.entity.QuizQuestion
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface QuizQuestionRepository : JpaRepository<QuizQuestion, UUID> {
    fun findAllByQuiz_IdOrderByQuestionOrderAsc(quizId: UUID): List<QuizQuestion>
}
