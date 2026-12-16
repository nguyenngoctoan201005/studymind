package com.example.studymind_frontend.feature.quiz.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.feature.quiz.data.remote.*
import com.example.studymind_frontend.feature.quiz.domain.model.*
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QuizRepositoryImpl @Inject constructor(
    private val quizApi: QuizApi,
    private val quizAiApi: QuizAiApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : QuizRepository {

    override suspend fun listQuizzes(
        documentId: String?,
        subjectId: String?,
        page: Int,
        size: Int
    ): AppResult<List<QuizSummary>> = withContext(dispatchers.io) {
        safeApiCall(json) {
            quizApi.listQuizzes(documentId, subjectId, page, size)
        }.map { pageDto -> pageDto.content.map { it.toDomain() } }
    }

    override suspend fun getQuizDetail(quizId: String): AppResult<QuizDetail> =
        withContext(dispatchers.io) {
            safeApiCall(json) { quizApi.getQuizDetail(quizId) }.map { it.toDomain() }
        }

    override suspend fun checkQuestionAnswer(
        quizId: String,
        questionId: String,
        selectedOptionIndex: Int
    ): AppResult<QuizQuestionCheckFeedback> = withContext(dispatchers.io) {
        safeApiCall(json) {
            quizApi.checkQuestionAnswer(
                quizId = quizId,
                questionId = questionId,
                request = CheckQuizAnswerRequestDto(selectedOptionIndex = selectedOptionIndex)
            )
        }.map { it.toDomain() }
    }

    override suspend fun generateQuiz(
        documentId: String?,
        subjectId: String?,
        title: String?,
        questionCount: Int,
        difficulty: QuizDifficulty,
        pageFrom: Int?,
        pageTo: Int?
    ): AppResult<QuizDetail> = withContext(dispatchers.io) {
        safeApiCall(json = json, indeterminateOnTimeout = true) {
            quizAiApi.generateQuiz(
                GenerateQuizRequestDto(
                    documentId = documentId,
                    subjectId = subjectId,
                    title = title?.trim()?.ifEmpty { null },
                    questionCount = questionCount,
                    difficulty = difficulty.apiValue,
                    pageFrom = pageFrom,
                    pageTo = pageTo
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteQuiz(quizId: String): AppResult<Unit> = withContext(dispatchers.io) {
        safeEmptyApiCall(json) { quizApi.deleteQuiz(quizId) }
    }

    override suspend fun startAttempt(quizId: String): AppResult<QuizAttemptSummary> =
        withContext(dispatchers.io) {
            safeApiCall(json) { quizApi.startAttempt(quizId) }.map { it.toDomain() }
        }

    override suspend fun listQuizAttempts(quizId: String): AppResult<List<QuizAttemptSummary>> =
        withContext(dispatchers.io) {
            safeApiCall(json) { quizApi.listQuizAttempts(quizId) }.map { list -> list.map { it.toDomain() } }
        }

    override suspend fun submitAttempt(
        attemptId: String,
        answers: Map<String, Int?>,
        durationSeconds: Int
    ): AppResult<QuizAttemptResult> = withContext(dispatchers.io) {
        safeApiCall(json) {
            quizApi.submitAttempt(
                attemptId = attemptId,
                request = SubmitQuizAttemptRequestDto(
                    answers = answers.map { (qId, idx) -> SubmitAnswerItemDto(qId, idx) },
                    durationSeconds = durationSeconds.coerceAtLeast(0)
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun getAttemptResult(attemptId: String): AppResult<QuizAttemptResult> =
        withContext(dispatchers.io) {
            safeApiCall(json) { quizApi.getAttemptResult(attemptId) }.map { it.toDomain() }
        }

    override suspend fun listWrongQuestions(
        documentId: String?,
        subjectId: String?,
        limit: Int
    ): AppResult<List<WrongQuestionItem>> = withContext(dispatchers.io) {
        safeApiCall(json) {
            quizApi.listWrongQuestions(documentId, subjectId, limit)
        }.map { list -> list.map { it.toDomain() } }
    }

    override suspend fun createWrongPracticeQuiz(
        documentId: String?,
        subjectId: String?,
        maxQuestions: Int
    ): AppResult<QuizDetail> = withContext(dispatchers.io) {
        safeApiCall(json) {
            quizApi.createWrongPracticeQuiz(
                CreateWrongPracticeQuizRequestDto(
                    documentId = documentId,
                    subjectId = subjectId,
                    maxQuestions = maxQuestions
                )
            )
        }.map { it.toDomain() }
    }
}

internal fun QuizSummaryResponseDto.toDomain(): QuizSummary = QuizSummary(
    id = id,
    title = title,
    subjectId = subjectId,
    subjectName = subjectName,
    documentId = documentId,
    documentTitle = documentTitle,
    difficulty = QuizDifficulty.fromRaw(difficulty),
    questionCount = questionCount,
    pageFrom = pageFrom,
    pageTo = pageTo,
    modelName = modelName,
    attemptCount = attemptCount,
    bestScore = bestScore,
    createdAt = createdAt
)

internal fun QuizQuestionResponseDto.toDomain(): QuizQuestion = QuizQuestion(
    id = id,
    questionOrder = questionOrder,
    questionType = QuizQuestionType.fromRaw(questionType),
    questionText = questionText,
    options = options,
    sourceDocumentId = sourceDocumentId,
    sourceDocumentName = sourceDocumentName,
    sourcePageNumber = sourcePageNumber
)

internal fun QuizDetailResponseDto.toDomain(): QuizDetail = QuizDetail(
    id = id,
    title = title,
    subjectId = subjectId,
    subjectName = subjectName,
    documentId = documentId,
    documentTitle = documentTitle,
    difficulty = QuizDifficulty.fromRaw(difficulty),
    questionCount = questionCount,
    pageFrom = pageFrom,
    pageTo = pageTo,
    modelName = modelName,
    createdAt = createdAt,
    questions = questions.sortedBy { it.questionOrder }.map { it.toDomain() }
)

internal fun QuizAttemptSummaryResponseDto.toDomain(): QuizAttemptSummary = QuizAttemptSummary(
    id = id,
    quizId = quizId,
    quizTitle = quizTitle,
    score = score,
    totalQuestions = totalQuestions,
    correctCount = correctCount,
    durationSeconds = durationSeconds,
    status = status,
    startedAt = startedAt,
    completedAt = completedAt
)

internal fun QuizAnswerReviewResponseDto.toDomain(): QuizAnswerReview = QuizAnswerReview(
    questionId = questionId,
    questionOrder = questionOrder,
    questionType = QuizQuestionType.fromRaw(questionType),
    questionText = questionText,
    options = options,
    selectedOptionIndex = selectedOptionIndex,
    correctOptionIndex = correctOptionIndex,
    isCorrect = isCorrect,
    explanation = explanation,
    sourceDocumentId = sourceDocumentId,
    sourceDocumentName = sourceDocumentName,
    sourcePageNumber = sourcePageNumber,
    sourceExcerpt = sourceExcerpt
)

internal fun QuizAttemptResultResponseDto.toDomain(): QuizAttemptResult = QuizAttemptResult(
    id = id,
    quizId = quizId,
    quizTitle = quizTitle,
    score = score,
    totalQuestions = totalQuestions,
    correctCount = correctCount,
    durationSeconds = durationSeconds,
    status = status,
    startedAt = startedAt,
    completedAt = completedAt,
    answers = answers.sortedBy { it.questionOrder }.map { it.toDomain() }
)

internal fun WrongQuestionResponseDto.toDomain(): WrongQuestionItem = WrongQuestionItem(
    questionId = questionId,
    quizId = quizId,
    quizTitle = quizTitle,
    questionType = QuizQuestionType.fromRaw(questionType),
    questionText = questionText,
    options = options,
    correctOptionIndex = correctOptionIndex,
    lastSelectedOptionIndex = lastSelectedOptionIndex,
    explanation = explanation,
    sourceDocumentId = sourceDocumentId,
    sourceDocumentName = sourceDocumentName,
    sourcePageNumber = sourcePageNumber,
    sourceExcerpt = sourceExcerpt,
    wrongCount = wrongCount,
    lastAnsweredAt = lastAnsweredAt
)

internal fun QuizQuestionCheckResponseDto.toDomain(): QuizQuestionCheckFeedback = QuizQuestionCheckFeedback(
    questionId = questionId,
    selectedOptionIndex = selectedOptionIndex,
    correctOptionIndex = correctOptionIndex,
    isCorrect = isCorrect,
    explanation = explanation,
    sourceDocumentId = sourceDocumentId,
    sourceDocumentName = sourceDocumentName,
    sourcePageNumber = sourcePageNumber,
    sourceExcerpt = sourceExcerpt
)
