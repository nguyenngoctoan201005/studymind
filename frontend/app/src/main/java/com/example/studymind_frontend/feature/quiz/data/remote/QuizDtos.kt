package com.example.studymind_frontend.feature.quiz.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class GenerateQuizRequestDto(
    val documentId: String? = null,
    val subjectId: String? = null,
    val title: String? = null,
    val questionCount: Int = 5,
    val difficulty: String = "MEDIUM",
    val pageFrom: Int? = null,
    val pageTo: Int? = null
)

@Serializable
data class CreateWrongPracticeQuizRequestDto(
    val documentId: String? = null,
    val subjectId: String? = null,
    val maxQuestions: Int = 10,
    val title: String? = null
)

@Serializable
data class SubmitAnswerItemDto(
    val questionId: String,
    val selectedOptionIndex: Int?
)

@Serializable
data class SubmitQuizAttemptRequestDto(
    val answers: List<SubmitAnswerItemDto>,
    val durationSeconds: Int? = null
)

@Serializable
data class QuizSummaryResponseDto(
    val id: String,
    val title: String,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val documentId: String? = null,
    val documentTitle: String? = null,
    val difficulty: String = "MEDIUM",
    val questionCount: Int = 0,
    val pageFrom: Int? = null,
    val pageTo: Int? = null,
    val modelName: String = "",
    val attemptCount: Long = 0L,
    val bestScore: Double? = null,
    val createdAt: String
)

@Serializable
data class QuizQuestionResponseDto(
    val id: String,
    val questionOrder: Int,
    val questionType: String = "MCQ",
    val questionText: String,
    val options: List<String> = emptyList(),
    val sourceDocumentId: String? = null,
    val sourceDocumentName: String? = null,
    val sourcePageNumber: Int? = null
)

@Serializable
data class QuizDetailResponseDto(
    val id: String,
    val title: String,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val documentId: String? = null,
    val documentTitle: String? = null,
    val difficulty: String = "MEDIUM",
    val questionCount: Int = 0,
    val pageFrom: Int? = null,
    val pageTo: Int? = null,
    val modelName: String = "",
    val createdAt: String,
    val questions: List<QuizQuestionResponseDto> = emptyList()
)

@Serializable
data class QuizAttemptSummaryResponseDto(
    val id: String,
    val quizId: String,
    val quizTitle: String,
    val score: Double = 0.0,
    val totalQuestions: Int = 0,
    val correctCount: Int = 0,
    val durationSeconds: Int = 0,
    val status: String = "IN_PROGRESS",
    val startedAt: String,
    val completedAt: String? = null
)

@Serializable
data class QuizAnswerReviewResponseDto(
    val questionId: String,
    val questionOrder: Int,
    val questionType: String = "MCQ",
    val questionText: String,
    val options: List<String> = emptyList(),
    val selectedOptionIndex: Int? = null,
    val correctOptionIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val sourceDocumentId: String? = null,
    val sourceDocumentName: String? = null,
    val sourcePageNumber: Int? = null,
    val sourceExcerpt: String? = null
)

@Serializable
data class QuizAttemptResultResponseDto(
    val id: String,
    val quizId: String,
    val quizTitle: String,
    val score: Double = 0.0,
    val totalQuestions: Int = 0,
    val correctCount: Int = 0,
    val durationSeconds: Int = 0,
    val status: String = "COMPLETED",
    val startedAt: String,
    val completedAt: String? = null,
    val answers: List<QuizAnswerReviewResponseDto> = emptyList()
)

@Serializable
data class WrongQuestionResponseDto(
    val questionId: String,
    val quizId: String,
    val quizTitle: String,
    val questionType: String = "MCQ",
    val questionText: String,
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int,
    val lastSelectedOptionIndex: Int? = null,
    val explanation: String,
    val sourceDocumentId: String? = null,
    val sourceDocumentName: String? = null,
    val sourcePageNumber: Int? = null,
    val sourceExcerpt: String? = null,
    val wrongCount: Int = 1,
    val lastAnsweredAt: String
)

@Serializable
data class CheckQuizAnswerRequestDto(
    val selectedOptionIndex: Int
)

@Serializable
data class QuizQuestionCheckResponseDto(
    val questionId: String,
    val selectedOptionIndex: Int,
    val correctOptionIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val sourceDocumentId: String? = null,
    val sourceDocumentName: String? = null,
    val sourcePageNumber: Int? = null,
    val sourceExcerpt: String? = null
)
