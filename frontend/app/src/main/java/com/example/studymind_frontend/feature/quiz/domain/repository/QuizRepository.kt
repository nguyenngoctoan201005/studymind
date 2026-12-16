package com.example.studymind_frontend.feature.quiz.domain.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.quiz.domain.model.*

interface QuizRepository {
    suspend fun listQuizzes(
        documentId: String? = null,
        subjectId: String? = null,
        page: Int = 0,
        size: Int = 50
    ): AppResult<List<QuizSummary>>

    suspend fun getQuizDetail(quizId: String): AppResult<QuizDetail>

    suspend fun checkQuestionAnswer(
        quizId: String,
        questionId: String,
        selectedOptionIndex: Int
    ): AppResult<QuizQuestionCheckFeedback>

    suspend fun generateQuiz(
        documentId: String? = null,
        subjectId: String? = null,
        title: String? = null,
        questionCount: Int = 5,
        difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,
        pageFrom: Int? = null,
        pageTo: Int? = null
    ): AppResult<QuizDetail>

    suspend fun deleteQuiz(quizId: String): AppResult<Unit>

    suspend fun startAttempt(quizId: String): AppResult<QuizAttemptSummary>

    suspend fun listQuizAttempts(quizId: String): AppResult<List<QuizAttemptSummary>>

    suspend fun submitAttempt(
        attemptId: String,
        answers: Map<String, Int?>,
        durationSeconds: Int
    ): AppResult<QuizAttemptResult>

    suspend fun getAttemptResult(attemptId: String): AppResult<QuizAttemptResult>

    suspend fun listWrongQuestions(
        documentId: String? = null,
        subjectId: String? = null,
        limit: Int = 30
    ): AppResult<List<WrongQuestionItem>>

    suspend fun createWrongPracticeQuiz(
        documentId: String? = null,
        subjectId: String? = null,
        maxQuestions: Int = 10
    ): AppResult<QuizDetail>
}
