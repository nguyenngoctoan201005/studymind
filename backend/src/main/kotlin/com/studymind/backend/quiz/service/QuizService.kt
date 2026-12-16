package com.studymind.backend.quiz.service

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.analytics.service.StudyAnalyticsService
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.quiz.dto.CheckQuizAnswerRequest
import com.studymind.backend.quiz.dto.CreateWrongPracticeQuizRequest
import com.studymind.backend.quiz.dto.GenerateQuizRequest
import com.studymind.backend.quiz.dto.QuizAnswerReviewResponse
import com.studymind.backend.quiz.dto.QuizAttemptResultResponse
import com.studymind.backend.quiz.dto.QuizAttemptSummaryResponse
import com.studymind.backend.quiz.dto.QuizDetailResponse
import com.studymind.backend.quiz.dto.QuizQuestionCheckResponse
import com.studymind.backend.quiz.dto.QuizQuestionResponse
import com.studymind.backend.quiz.dto.QuizSummaryResponse
import com.studymind.backend.quiz.dto.SubmitQuizAttemptRequest
import com.studymind.backend.quiz.dto.WrongQuestionResponse
import com.studymind.backend.quiz.entity.Quiz
import com.studymind.backend.quiz.entity.QuizAttempt
import com.studymind.backend.quiz.entity.QuizAttemptAnswer
import com.studymind.backend.quiz.entity.QuizQuestion
import com.studymind.backend.quiz.enums.QuizAttemptStatus
import com.studymind.backend.quiz.enums.QuizDifficulty
import com.studymind.backend.quiz.repository.QuizAttemptAnswerRepository
import com.studymind.backend.quiz.repository.QuizAttemptRepository
import com.studymind.backend.quiz.repository.QuizQuestionRepository
import com.studymind.backend.quiz.repository.QuizRepository
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt

@Service
class QuizService(
    private val quizRepository: QuizRepository,
    private val quizQuestionRepository: QuizQuestionRepository,
    private val quizAttemptRepository: QuizAttemptRepository,
    private val quizAttemptAnswerRepository: QuizAttemptAnswerRepository,
    private val documentRepository: DocumentRepository,
    private val subjectRepository: SubjectRepository,
    private val userRepository: UserRepository,
    private val vectorStoreService: VectorStoreService,
    private val quizGenerationService: QuizGenerationService,
    private val studyAnalyticsService: StudyAnalyticsService,
    private val objectMapper: ObjectMapper
) {
    private val log = LoggerFactory.getLogger(QuizService::class.java)

    fun generateQuiz(userId: UUID, request: GenerateQuizRequest): QuizDetailResponse {
        validateGenerateRequest(request)

        val resolved = resolveGenerationScope(userId, request)
        val sourceChunks = loadSourceChunks(
            userId = userId,
            documents = resolved.documents,
            pageFrom = request.pageFrom,
            pageTo = request.pageTo
        )
        if (sourceChunks.isEmpty()) {
            throw BusinessException(ErrorCode.QUIZ_SOURCE_EMPTY)
        }

        val generated = quizGenerationService.generateQuiz(
            scopeLabel = resolved.scopeLabel,
            sourceChunks = sourceChunks,
            questionCount = request.questionCount,
            difficulty = request.difficulty
        )

        val finalTitle = request.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: generated.suggestedTitle
            ?: "Quiz: ${resolved.scopeLabel}".take(255)

        return saveGeneratedQuiz(
            userId = userId,
            subject = resolved.subject,
            document = resolved.primaryDocument,
            title = finalTitle,
            difficulty = request.difficulty,
            pageFrom = request.pageFrom,
            pageTo = request.pageTo,
            modelName = generated.modelName,
            drafts = generated.questions
        )
    }

    @Transactional
    fun saveGeneratedQuiz(
        userId: UUID,
        subject: Subject?,
        document: Document?,
        title: String,
        difficulty: QuizDifficulty,
        pageFrom: Int?,
        pageTo: Int?,
        modelName: String,
        drafts: List<GeneratedQuizQuestionDraft>
    ): QuizDetailResponse {
        val quiz = quizRepository.saveAndFlush(
            Quiz(
                user = userRepository.getReferenceById(userId),
                subject = subject?.id?.let { subjectRepository.getReferenceById(it) },
                document = document?.id?.let { documentRepository.getReferenceById(it) },
                title = title.take(255),
                difficulty = difficulty,
                questionCount = drafts.size,
                pageFrom = pageFrom,
                pageTo = pageTo,
                modelName = modelName.take(150)
            )
        )

        val savedQuestions = drafts.mapIndexed { idx, draft ->
            quizQuestionRepository.save(
                QuizQuestion(
                    quiz = quiz,
                    questionOrder = idx + 1,
                    questionType = draft.questionType,
                    questionText = draft.questionText,
                    optionsJson = objectMapper.writeValueAsString(draft.options),
                    correctOptionIndex = draft.correctOptionIndex,
                    explanation = draft.explanation,
                    sourceDocument = draft.sourceDocumentId?.let { documentRepository.getReferenceById(it) },
                    sourceDocumentName = draft.sourceDocumentName,
                    sourcePageNumber = draft.sourcePageNumber,
                    sourceExcerpt = draft.sourceExcerpt
                )
            )
        }
        quizQuestionRepository.flush()

        log.info("Created AI quiz id={} userId={} questions={}", quiz.id, userId, savedQuestions.size)
        return toDetailResponse(
            quiz = quiz,
            subjectName = subject?.name,
            documentTitle = document?.title,
            questions = savedQuestions
        )
    }

    @Transactional(readOnly = true)
    fun listQuizzes(
        userId: UUID,
        documentId: UUID? = null,
        subjectId: UUID? = null,
        page: Int = 0,
        size: Int = 20
    ): PageResponse<QuizSummaryResponse> {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(ErrorCode.INVALID_PAGINATION)
        }
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))
        val quizPage = quizRepository.searchUserQuizzes(userId, documentId, subjectId, pageable)

        val quizIds = quizPage.content.mapNotNull { it.id }
        val statsByQuizId = if (quizIds.isEmpty()) {
            emptyMap()
        } else {
            quizAttemptRepository.summarizeByQuizIds(userId, quizIds).associateBy { it.getQuizId() }
        }

        val mapped = quizPage.map { quiz ->
            val qid = requireNotNull(quiz.id)
            val stats = statsByQuizId[qid]
            QuizSummaryResponse(
                id = qid,
                title = quiz.title,
                subjectId = quiz.subject?.id,
                subjectName = quiz.subject?.name,
                documentId = quiz.document?.id,
                documentTitle = quiz.document?.title,
                difficulty = quiz.difficulty,
                questionCount = quiz.questionCount,
                pageFrom = quiz.pageFrom,
                pageTo = quiz.pageTo,
                modelName = quiz.modelName,
                attemptCount = stats?.getAttemptCount() ?: 0L,
                bestScore = stats?.getBestScore(),
                createdAt = quiz.createdAt ?: Instant.now()
            )
        }
        return PageResponse.from(mapped)
    }

    @Transactional(readOnly = true)
    fun getQuizDetail(userId: UUID, quizId: UUID): QuizDetailResponse {
        val quiz = quizRepository.findByIdAndUser_Id(quizId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_NOT_FOUND)
        val questions = quizQuestionRepository.findAllByQuiz_IdOrderByQuestionOrderAsc(quizId)
        return toDetailResponse(
            quiz = quiz,
            subjectName = quiz.subject?.name,
            documentTitle = quiz.document?.title,
            questions = questions
        )
    }

    @Transactional(readOnly = true)
    fun checkQuestionAnswer(
        userId: UUID,
        quizId: UUID,
        questionId: UUID,
        request: CheckQuizAnswerRequest
    ): QuizQuestionCheckResponse {
        quizRepository.findByIdAndUser_Id(quizId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_NOT_FOUND)
        val question = quizQuestionRepository.findAllByQuiz_IdOrderByQuestionOrderAsc(quizId)
            .firstOrNull { it.id == questionId }
            ?: throw BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Quiz question not found")

        val options = parseOptions(question.optionsJson)
        if (request.selectedOptionIndex !in options.indices) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("selectedOptionIndex" to "Option index out of bounds")
            )
        }

        return QuizQuestionCheckResponse(
            questionId = requireNotNull(question.id),
            selectedOptionIndex = request.selectedOptionIndex,
            correctOptionIndex = question.correctOptionIndex,
            isCorrect = request.selectedOptionIndex == question.correctOptionIndex,
            explanation = question.explanation,
            sourceDocumentId = question.sourceDocument?.id,
            sourceDocumentName = question.sourceDocumentName,
            sourcePageNumber = question.sourcePageNumber,
            sourceExcerpt = question.sourceExcerpt
        )
    }

    @Transactional
    fun deleteQuiz(userId: UUID, quizId: UUID) {
        val quiz = quizRepository.findByIdAndUser_Id(quizId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_NOT_FOUND)
        quizRepository.delete(quiz)
        quizRepository.flush()
    }

    @Transactional
    fun startAttempt(userId: UUID, quizId: UUID): QuizAttemptSummaryResponse {
        val quiz = quizRepository.findByIdAndUser_Id(quizId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_NOT_FOUND)
        val attempt = quizAttemptRepository.saveAndFlush(
            QuizAttempt(
                quiz = quiz,
                user = userRepository.getReferenceById(userId),
                totalQuestions = quiz.questionCount,
                status = QuizAttemptStatus.IN_PROGRESS
            )
        )
        return toAttemptSummary(attempt, quiz.title)
    }

    @Transactional
    fun submitAttempt(
        userId: UUID,
        attemptId: UUID,
        request: SubmitQuizAttemptRequest
    ): QuizAttemptResultResponse {
        val attempt = quizAttemptRepository.findByIdAndUser_Id(attemptId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND)

        if (attempt.status == QuizAttemptStatus.COMPLETED) {
            throw BusinessException(ErrorCode.QUIZ_ATTEMPT_ALREADY_COMPLETED)
        }

        val quiz = attempt.quiz
        val quizId = requireNotNull(quiz.id)
        val questions = quizQuestionRepository.findAllByQuiz_IdOrderByQuestionOrderAsc(quizId)
        val submittedByQuestionId = request.answers.associateBy { it.questionId }

        var correctCount = 0
        val savedAnswers = mutableListOf<QuizAttemptAnswer>()
        val now = Instant.now()

        for (question in questions) {
            val qid = requireNotNull(question.id)
            val submitted = submittedByQuestionId[qid]
            val selectedIdx = submitted?.selectedOptionIndex
            val isCorrect = selectedIdx != null && selectedIdx == question.correctOptionIndex
            if (isCorrect) correctCount++

            savedAnswers.add(
                quizAttemptAnswerRepository.save(
                    QuizAttemptAnswer(
                        attempt = attempt,
                        question = question,
                        selectedOptionIndex = selectedIdx,
                        isCorrect = isCorrect,
                        answeredAt = now
                    )
                )
            )
        }
        quizAttemptAnswerRepository.flush()

        val total = questions.size.coerceAtLeast(1)
        val score = ((correctCount.toDouble() / total.toDouble()) * 1000.0).roundToInt() / 10.0
        val computedDuration = request.durationSeconds
            ?: attempt.startedAt?.let { ((now.epochSecond - it.epochSecond).toInt()).coerceAtLeast(0) }
            ?: 0

        attempt.correctCount = correctCount
        attempt.totalQuestions = questions.size
        attempt.score = score
        attempt.durationSeconds = computedDuration.coerceAtLeast(0)
        attempt.status = QuizAttemptStatus.COMPLETED
        attempt.completedAt = now
        val updatedAttempt = quizAttemptRepository.saveAndFlush(attempt)
        studyAnalyticsService.recordQuizCompletionActivity(userId, updatedAttempt.durationSeconds)

        return QuizAttemptResultResponse(
            id = requireNotNull(updatedAttempt.id),
            quizId = quizId,
            quizTitle = quiz.title,
            score = updatedAttempt.score,
            totalQuestions = updatedAttempt.totalQuestions,
            correctCount = updatedAttempt.correctCount,
            durationSeconds = updatedAttempt.durationSeconds,
            status = updatedAttempt.status,
            startedAt = updatedAttempt.startedAt ?: now,
            completedAt = updatedAttempt.completedAt,
            answers = savedAnswers.map { toAnswerReview(it) }
        )
    }

    @Transactional(readOnly = true)
    fun getAttemptResult(userId: UUID, attemptId: UUID): QuizAttemptResultResponse {
        val attempt = quizAttemptRepository.findByIdAndUser_Id(attemptId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND)
        val answers = quizAttemptAnswerRepository.findAllWithQuestionByAttemptId(attemptId)
        val quiz = attempt.quiz
        return QuizAttemptResultResponse(
            id = requireNotNull(attempt.id),
            quizId = requireNotNull(quiz.id),
            quizTitle = quiz.title,
            score = attempt.score,
            totalQuestions = attempt.totalQuestions,
            correctCount = attempt.correctCount,
            durationSeconds = attempt.durationSeconds,
            status = attempt.status,
            startedAt = attempt.startedAt ?: Instant.now(),
            completedAt = attempt.completedAt,
            answers = answers.map { toAnswerReview(it) }
        )
    }

    @Transactional(readOnly = true)
    fun listQuizAttempts(userId: UUID, quizId: UUID): List<QuizAttemptSummaryResponse> {
        val quiz = quizRepository.findByIdAndUser_Id(quizId, userId)
            ?: throw BusinessException(ErrorCode.QUIZ_NOT_FOUND)
        return quizAttemptRepository
            .findAllByQuiz_IdAndUser_IdOrderByStartedAtDesc(quizId, userId)
            .map { toAttemptSummary(it, quiz.title) }
    }

    @Transactional(readOnly = true)
    fun listWrongQuestions(
        userId: UUID,
        documentId: UUID? = null,
        subjectId: UUID? = null,
        limit: Int = 30
    ): List<WrongQuestionResponse> {
        val safeLimit = limit.coerceIn(1, 100)
        val allAnswers = quizAttemptAnswerRepository.findCompletedAnswersForUser(userId, documentId, subjectId)

        // Group by questionId (answers are ordered by answeredAt DESC, so first is latest).
        val groupedByQuestion = LinkedHashMap<UUID, MutableList<QuizAttemptAnswer>>()
        for (ans in allAnswers) {
            val qid = ans.question.id ?: continue
            groupedByQuestion.computeIfAbsent(qid) { mutableListOf() }.add(ans)
        }

        val wrongList = mutableListOf<WrongQuestionResponse>()
        for ((_, history) in groupedByQuestion) {
            val latest = history.first()
            // Keep questions whose latest attempt was still incorrect
            if (latest.isCorrect) continue
            val wrongCount = history.count { !it.isCorrect }
            val q = latest.question
            wrongList.add(
                WrongQuestionResponse(
                    questionId = requireNotNull(q.id),
                    quizId = requireNotNull(q.quiz.id),
                    quizTitle = q.quiz.title,
                    questionType = q.questionType,
                    questionText = q.questionText,
                    options = parseOptions(q.optionsJson),
                    correctOptionIndex = q.correctOptionIndex,
                    lastSelectedOptionIndex = latest.selectedOptionIndex,
                    explanation = q.explanation,
                    sourceDocumentId = q.sourceDocument?.id,
                    sourceDocumentName = q.sourceDocumentName,
                    sourcePageNumber = q.sourcePageNumber,
                    sourceExcerpt = q.sourceExcerpt,
                    wrongCount = wrongCount,
                    lastAnsweredAt = latest.answeredAt ?: Instant.now()
                )
            )
            if (wrongList.size >= safeLimit) break
        }
        return wrongList
    }

    @Transactional
    fun createWrongPracticeQuiz(
        userId: UUID,
        request: CreateWrongPracticeQuizRequest
    ): QuizDetailResponse {
        val wrongQuestions = listWrongQuestions(
            userId = userId,
            documentId = request.documentId,
            subjectId = request.subjectId,
            limit = request.maxQuestions
        )
        if (wrongQuestions.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.QUIZ_SOURCE_EMPTY,
                message = "No wrong questions available to create a practice quiz"
            )
        }

        val doc = request.documentId?.let { documentRepository.findByIdAndUser_Id(it, userId) }
        val subject = request.subjectId?.let { subjectRepository.findByIdAndUser_Id(it, userId) } ?: doc?.subject

        val title = request.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Ôn tập câu sai (${wrongQuestions.size} câu)"

        val drafts = wrongQuestions.map { wq ->
            GeneratedQuizQuestionDraft(
                questionType = wq.questionType,
                questionText = wq.questionText,
                options = wq.options,
                correctOptionIndex = wq.correctOptionIndex,
                explanation = wq.explanation,
                sourceDocumentId = wq.sourceDocumentId,
                sourceDocumentName = wq.sourceDocumentName,
                sourcePageNumber = wq.sourcePageNumber,
                sourceExcerpt = wq.sourceExcerpt
            )
        }

        return saveGeneratedQuiz(
            userId = userId,
            subject = subject,
            document = doc,
            title = title,
            difficulty = QuizDifficulty.MEDIUM,
            pageFrom = null,
            pageTo = null,
            modelName = "wrong-question-bank",
            drafts = drafts
        )
    }

    private data class ResolvedScope(
        val scopeLabel: String,
        val subject: Subject?,
        val primaryDocument: Document?,
        val documents: List<Document>
    )

    private fun validateGenerateRequest(request: GenerateQuizRequest) {
        if (request.documentId == null && request.subjectId == null) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("documentId" to "Either documentId or subjectId must be provided")
            )
        }
        if (request.pageFrom != null && request.pageTo != null && request.pageFrom > request.pageTo) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("pageTo" to "pageTo must be greater than or equal to pageFrom")
            )
        }
    }

    private fun resolveGenerationScope(userId: UUID, request: GenerateQuizRequest): ResolvedScope {
        if (request.documentId != null) {
            val doc = documentRepository.findDetailByIdAndUserId(request.documentId, userId)
                ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
            if (doc.status != DocumentStatus.READY) {
                throw BusinessException(
                    errorCode = ErrorCode.DOCUMENT_NOT_READY,
                    message = "Document '${doc.title}' must be in READY status before generating a quiz"
                )
            }
            val maxPages = doc.totalPages
            if (maxPages != null) {
                if (request.pageFrom != null && request.pageFrom > maxPages) {
                    throw BusinessException(
                        errorCode = ErrorCode.VALIDATION_ERROR,
                        message = "Trang bắt đầu (${request.pageFrom}) không được vượt quá tổng số trang của tài liệu ($maxPages trang).",
                        fieldErrors = mapOf("pageFrom" to "Trang bắt đầu không được vượt quá $maxPages")
                    )
                }
                if (request.pageTo != null && request.pageTo > maxPages) {
                    throw BusinessException(
                        errorCode = ErrorCode.VALIDATION_ERROR,
                        message = "Trang kết thúc (${request.pageTo}) không được vượt quá tổng số trang của tài liệu ($maxPages trang).",
                        fieldErrors = mapOf("pageTo" to "Trang kết thúc không được vượt quá $maxPages")
                    )
                }
            }
            val rangeSuffix = when {
                request.pageFrom != null && request.pageTo != null -> " (Tr. ${request.pageFrom}–${request.pageTo})"
                request.pageFrom != null -> " (Từ Tr. ${request.pageFrom})"
                request.pageTo != null -> " (Đến Tr. ${request.pageTo})"
                else -> ""
            }
            return ResolvedScope(
                scopeLabel = "${doc.title}$rangeSuffix",
                subject = doc.subject,
                primaryDocument = doc,
                documents = listOf(doc)
            )
        }

        val subjectId = requireNotNull(request.subjectId)
        val subject = subjectRepository.findByIdAndUser_Id(subjectId, userId)
            ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)

        val readyDocs = documentRepository
            .findAllByUser_IdAndSubject_IdAndStatusOrderByCreatedAtDesc(userId, subjectId, DocumentStatus.READY)
            .take(MAX_SUBJECT_DOCS)
        if (readyDocs.isEmpty()) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_NOT_READY,
                message = "Subject '${subject.name}' has no READY documents to generate a quiz"
            )
        }

        return ResolvedScope(
            scopeLabel = subject.name,
            subject = subject,
            primaryDocument = if (readyDocs.size == 1) readyDocs.first() else null,
            documents = readyDocs
        )
    }

    private fun loadSourceChunks(
        userId: UUID,
        documents: List<Document>,
        pageFrom: Int?,
        pageTo: Int?
    ): List<SourceChunkItem> {
        val perDocLimit = (MAX_TOTAL_SOURCE_CHUNKS / documents.size.coerceAtLeast(1)).coerceAtLeast(40)
        val items = mutableListOf<SourceChunkItem>()
        for (doc in documents) {
            val docId = requireNotNull(doc.id)
            val ordered = vectorStoreService.getDocumentChunksOrdered(
                documentId = docId,
                userId = userId,
                processingVersion = doc.processingVersion,
                maxChunks = perDocLimit
            )
            val filtered = ordered.filter { chunk ->
                val afterStart = pageFrom == null || chunk.pageNumber >= pageFrom
                val beforeEnd = pageTo == null || chunk.pageNumber <= pageTo
                afterStart && beforeEnd
            }
            for (chunk in filtered) {
                items.add(
                    SourceChunkItem(
                        refIndex = items.size + 1,
                        documentId = docId,
                        documentTitle = doc.title,
                        chunk = chunk
                    )
                )
            }
        }
        return items
    }

    private fun toDetailResponse(
        quiz: Quiz,
        subjectName: String?,
        documentTitle: String?,
        questions: List<QuizQuestion>
    ): QuizDetailResponse = QuizDetailResponse(
        id = requireNotNull(quiz.id),
        title = quiz.title,
        subjectId = quiz.subject?.id,
        subjectName = subjectName,
        documentId = quiz.document?.id,
        documentTitle = documentTitle,
        difficulty = quiz.difficulty,
        questionCount = questions.size,
        pageFrom = quiz.pageFrom,
        pageTo = quiz.pageTo,
        modelName = quiz.modelName,
        createdAt = quiz.createdAt ?: Instant.now(),
        questions = questions.map { q ->
            QuizQuestionResponse(
                id = requireNotNull(q.id),
                questionOrder = q.questionOrder,
                questionType = q.questionType,
                questionText = q.questionText,
                options = parseOptions(q.optionsJson),
                sourceDocumentId = q.sourceDocument?.id,
                sourceDocumentName = q.sourceDocumentName,
                sourcePageNumber = q.sourcePageNumber
            )
        }
    )

    private fun toAttemptSummary(attempt: QuizAttempt, quizTitle: String): QuizAttemptSummaryResponse =
        QuizAttemptSummaryResponse(
            id = requireNotNull(attempt.id),
            quizId = requireNotNull(attempt.quiz.id),
            quizTitle = quizTitle,
            score = attempt.score,
            totalQuestions = attempt.totalQuestions,
            correctCount = attempt.correctCount,
            durationSeconds = attempt.durationSeconds,
            status = attempt.status,
            startedAt = attempt.startedAt ?: Instant.now(),
            completedAt = attempt.completedAt
        )

    private fun toAnswerReview(answer: QuizAttemptAnswer): QuizAnswerReviewResponse {
        val q = answer.question
        return QuizAnswerReviewResponse(
            questionId = requireNotNull(q.id),
            questionOrder = q.questionOrder,
            questionType = q.questionType,
            questionText = q.questionText,
            options = parseOptions(q.optionsJson),
            selectedOptionIndex = answer.selectedOptionIndex,
            correctOptionIndex = q.correctOptionIndex,
            isCorrect = answer.isCorrect,
            explanation = q.explanation,
            sourceDocumentId = q.sourceDocument?.id,
            sourceDocumentName = q.sourceDocumentName,
            sourcePageNumber = q.sourcePageNumber,
            sourceExcerpt = q.sourceExcerpt
        )
    }

    private fun parseOptions(optionsJson: String): List<String> = try {
        val node = objectMapper.readTree(optionsJson)
        if (node.isArray) {
            (0 until node.size()).map { i -> node.get(i).asString("") }
        } else {
            emptyList()
        }
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        private const val MAX_PAGE_SIZE = 100
        private const val MAX_SUBJECT_DOCS = 5
        private const val MAX_TOTAL_SOURCE_CHUNKS = 300
    }
}
