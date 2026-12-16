package com.example.studymind_frontend.feature.quiz.domain.model

enum class QuizDifficulty(val apiValue: String, val label: String) {
    EASY("EASY", "Dễ"),
    MEDIUM("MEDIUM", "Trung bình"),
    HARD("HARD", "Khó");

    companion object {
        fun fromRaw(raw: String?): QuizDifficulty =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

enum class QuizQuestionType {
    MCQ,
    TRUE_FALSE;

    companion object {
        fun fromRaw(raw: String?): QuizQuestionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MCQ
    }
}

enum class QuizAttemptStatus {
    IN_PROGRESS,
    COMPLETED;

    companion object {
        fun fromRaw(raw: String?): QuizAttemptStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: IN_PROGRESS
    }
}

data class QuizSummary(
    val id: String,
    val title: String,
    val subjectId: String?,
    val subjectName: String?,
    val documentId: String?,
    val documentTitle: String?,
    val difficulty: QuizDifficulty,
    val questionCount: Int,
    val pageFrom: Int?,
    val pageTo: Int?,
    val modelName: String,
    val attemptCount: Long,
    val bestScore: Double?,
    val createdAt: String
)

data class QuizQuestion(
    val id: String,
    val questionOrder: Int,
    val questionType: QuizQuestionType,
    val questionText: String,
    val options: List<String>,
    val sourceDocumentId: String?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?
)

data class QuizDetail(
    val id: String,
    val title: String,
    val subjectId: String?,
    val subjectName: String?,
    val documentId: String?,
    val documentTitle: String?,
    val difficulty: QuizDifficulty,
    val questionCount: Int,
    val pageFrom: Int?,
    val pageTo: Int?,
    val modelName: String,
    val createdAt: String,
    val questions: List<QuizQuestion>
)

data class QuizAttemptSummary(
    val id: String,
    val quizId: String,
    val quizTitle: String,
    val score: Double,
    val totalQuestions: Int,
    val correctCount: Int,
    val durationSeconds: Int,
    val status: String,
    val startedAt: String,
    val completedAt: String?
) {
    val attemptStatus: QuizAttemptStatus
        get() = QuizAttemptStatus.fromRaw(status)
}

data class QuizAnswerReview(
    val questionId: String,
    val questionOrder: Int,
    val questionType: QuizQuestionType,
    val questionText: String,
    val options: List<String>,
    val selectedOptionIndex: Int?,
    val correctOptionIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val sourceDocumentId: String?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceExcerpt: String?
)

data class QuizAttemptResult(
    val id: String,
    val quizId: String,
    val quizTitle: String,
    val score: Double,
    val totalQuestions: Int,
    val correctCount: Int,
    val durationSeconds: Int,
    val status: String,
    val startedAt: String,
    val completedAt: String?,
    val answers: List<QuizAnswerReview>
) {
    val attemptStatus: QuizAttemptStatus
        get() = QuizAttemptStatus.fromRaw(status)
}

data class WrongQuestionItem(
    val questionId: String,
    val quizId: String,
    val quizTitle: String,
    val questionType: QuizQuestionType,
    val questionText: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val lastSelectedOptionIndex: Int?,
    val explanation: String,
    val sourceDocumentId: String?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceExcerpt: String?,
    val wrongCount: Int,
    val lastAnsweredAt: String
)

data class QuizQuestionCheckFeedback(
    val questionId: String,
    val selectedOptionIndex: Int,
    val correctOptionIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val sourceDocumentId: String?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceExcerpt: String?
)
