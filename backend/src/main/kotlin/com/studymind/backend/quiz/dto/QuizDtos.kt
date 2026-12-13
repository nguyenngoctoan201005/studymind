package com.studymind.backend.quiz.dto

import com.studymind.backend.quiz.enums.QuizAttemptStatus
import com.studymind.backend.quiz.enums.QuizDifficulty
import com.studymind.backend.quiz.enums.QuizQuestionType
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

data class GenerateQuizRequest(
    val documentId: UUID? = null,
    val subjectId: UUID? = null,

    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String? = null,

    @field:Min(3, message = "Question count must be at least 3")
    @field:Max(20, message = "Question count must not exceed 20")
    val questionCount: Int = 5,

    val difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,

    @field:Min(1, message = "pageFrom must be >= 1")
    val pageFrom: Int? = null,

    @field:Min(1, message = "pageTo must be >= 1")
    val pageTo: Int? = null
)

data class QuizSummaryResponse(
    val id: UUID,
    val title: String,
    val subjectId: UUID?,
    val subjectName: String?,
    val documentId: UUID?,
    val documentTitle: String?,
    val difficulty: QuizDifficulty,
    val questionCount: Int,
    val pageFrom: Int?,
    val pageTo: Int?,
    val modelName: String,
    val attemptCount: Long,
    val bestScore: Double?,
    val createdAt: Instant
)

data class QuizQuestionResponse(
    val id: UUID,
    val questionOrder: Int,
    val questionType: QuizQuestionType,
    val questionText: String,
    val options: List<String>,
    val sourceDocumentId: UUID?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?
)

data class QuizDetailResponse(
    val id: UUID,
    val title: String,
    val subjectId: UUID?,
    val subjectName: String?,
    val documentId: UUID?,
    val documentTitle: String?,
    val difficulty: QuizDifficulty,
    val questionCount: Int,
    val pageFrom: Int?,
    val pageTo: Int?,
    val modelName: String,
    val createdAt: Instant,
    val questions: List<QuizQuestionResponse>
)

data class SubmitAnswerItem(
    val questionId: UUID,
    val selectedOptionIndex: Int?
)

data class SubmitQuizAttemptRequest(
    val answers: List<@Valid SubmitAnswerItem>,
    @field:Min(0)
    val durationSeconds: Int? = null
)

data class CheckQuizAnswerRequest(
    @field:Min(0, message = "selectedOptionIndex must be >= 0")
    val selectedOptionIndex: Int
)

data class QuizQuestionCheckResponse(
    val questionId: UUID,
    val selectedOptionIndex: Int,
    val correctOptionIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val sourceDocumentId: UUID?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceExcerpt: String?
)

data class QuizAnswerReviewResponse(
    val questionId: UUID,
    val questionOrder: Int,
    val questionType: QuizQuestionType,
    val questionText: String,
    val options: List<String>,
    val selectedOptionIndex: Int?,
    val correctOptionIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val sourceDocumentId: UUID?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceExcerpt: String?
)

data class QuizAttemptSummaryResponse(
    val id: UUID,
    val quizId: UUID,
    val quizTitle: String,
    val score: Double,
    val totalQuestions: Int,
    val correctCount: Int,
    val durationSeconds: Int,
    val status: QuizAttemptStatus,
    val startedAt: Instant,
    val completedAt: Instant?
)

data class QuizAttemptResultResponse(
    val id: UUID,
    val quizId: UUID,
    val quizTitle: String,
    val score: Double,
    val totalQuestions: Int,
    val correctCount: Int,
    val durationSeconds: Int,
    val status: QuizAttemptStatus,
    val startedAt: Instant,
    val completedAt: Instant?,
    val answers: List<QuizAnswerReviewResponse>
)

data class WrongQuestionResponse(
    val questionId: UUID,
    val quizId: UUID,
    val quizTitle: String,
    val questionType: QuizQuestionType,
    val questionText: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val lastSelectedOptionIndex: Int?,
    val explanation: String,
    val sourceDocumentId: UUID?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceExcerpt: String?,
    val wrongCount: Int,
    val lastAnsweredAt: Instant
)

data class CreateWrongPracticeQuizRequest(
    val documentId: UUID? = null,
    val subjectId: UUID? = null,
    @field:Min(1)
    @field:Max(20)
    val maxQuestions: Int = 10,
    @field:Size(max = 255)
    val title: String? = null
)
