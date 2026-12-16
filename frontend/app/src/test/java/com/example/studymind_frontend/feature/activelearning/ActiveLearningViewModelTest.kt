package com.example.studymind_frontend.feature.activelearning

import androidx.lifecycle.SavedStateHandle
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.flashcard.domain.model.*
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.flashcard.presentation.FlashcardDeckDetailViewModel
import com.example.studymind_frontend.feature.flashcard.presentation.FlashcardReviewViewModel
import com.example.studymind_frontend.feature.flashcard.presentation.PageRangeValidationResult
import com.example.studymind_frontend.feature.flashcard.presentation.formatFlashcardReviewInterval
import com.example.studymind_frontend.feature.flashcard.presentation.validateDocumentPageRange
import com.example.studymind_frontend.feature.quiz.domain.model.*
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import com.example.studymind_frontend.feature.quiz.presentation.QuizPlayerEvent
import com.example.studymind_frontend.feature.quiz.presentation.QuizPlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveLearningViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `QuizPlayerViewModel tracks selections and submits attempt returning NavigateToResult`() = runTest {
        val fakeRepo = FakeQuizRepo()
        val vm = QuizPlayerViewModel(
            savedStateHandle = SavedStateHandle(mapOf("quizId" to "quiz-1")),
            quizRepository = fakeRepo
        )
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.totalQuestions)
        vm.onSelectOption("q1", 1)
        vm.onNext()
        assertEquals(1, vm.uiState.value.currentIndex)
        assertTrue(vm.uiState.value.isLastQuestion)

        vm.onSelectOption("q2", 0)
        vm.onSubmit()
        advanceUntilIdle()

        val event = vm.events.first()
        assertTrue(event is QuizPlayerEvent.NavigateToResult)
        assertEquals("att-1", (event as QuizPlayerEvent.NavigateToResult).attemptId)
        assertEquals(mapOf("q1" to 1, "q2" to 0), fakeRepo.lastSubmittedAnswers)
    }

    @Test
    fun `FlashcardReviewViewModel flips card, records rating, and advances to completed state`() = runTest {
        val fakeRepo = FakeFlashcardRepo()
        val vm = FlashcardReviewViewModel(
            savedStateHandle = SavedStateHandle(),
            flashcardRepository = fakeRepo
        )
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.queue.size)
        assertFalse(vm.uiState.value.isFlipped)

        vm.onToggleFlip()
        assertTrue(vm.uiState.value.isFlipped)

        vm.onSubmitRating(FlashcardReviewRating.GOOD)
        advanceUntilIdle()

        assertEquals(FlashcardReviewRating.GOOD, fakeRepo.lastRating)
        assertTrue(vm.uiState.value.isCompleted)
        assertEquals(1, vm.uiState.value.reviewedCount)
    }

    @Test
    fun `QuizPlayerViewModel instant check reveals feedback and locks checked question`() = runTest {
        val fakeRepo = FakeQuizRepo()
        val vm = QuizPlayerViewModel(
            savedStateHandle = SavedStateHandle(mapOf("quizId" to "quiz-1")),
            quizRepository = fakeRepo
        )
        advanceUntilIdle()

        vm.onToggleInstantCheck()
        assertTrue(vm.uiState.value.instantCheckEnabled)

        vm.onSelectOption("q1", 2)
        vm.onCheckCurrentAnswer()
        advanceUntilIdle()

        val fb = vm.uiState.value.currentFeedback
        assertEquals(false, fb?.isCorrect)
        assertEquals(1, fb?.correctOptionIndex)
        assertEquals(3, fb?.sourcePageNumber)

        // Changing selection after instant check is locked
        vm.onSelectOption("q1", 0)
        assertEquals(2, vm.uiState.value.selectedAnswers["q1"])
    }

    @Test
    fun `FlashcardDeckDetailViewModel updates an existing card cleanly`() = runTest {
        val fakeRepo = FakeFlashcardRepo()
        val vm = FlashcardDeckDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("deckId" to "d1")),
            flashcardRepository = fakeRepo
        )
        advanceUntilIdle()

        vm.onUpdateCard("c1", "Updated Front", "Updated Back", "Updated Hint")
        advanceUntilIdle()

        assertEquals("Updated Front", fakeRepo.lastUpdatedFront)

        vm.onUpdateDeck("Updated Deck", "Updated Description")
        advanceUntilIdle()

        assertEquals("Updated Deck", fakeRepo.lastUpdatedDeckTitle)
    }

    @Test
    fun `validateDocumentPageRange rejects blank pages and pages exceeding document totalPages`() {
        val emptyResult = validateDocumentPageRange("", "", totalPages = 10, required = true)
        assertTrue(emptyResult is PageRangeValidationResult.Invalid)
        assertTrue((emptyResult as PageRangeValidationResult.Invalid).fromError)
        assertTrue(emptyResult.toError)

        val partialResult = validateDocumentPageRange("1", "", totalPages = 10, required = true)
        assertTrue(partialResult is PageRangeValidationResult.Invalid)

        val overFrom = validateDocumentPageRange("11", "12", totalPages = 10, required = true)
        assertTrue(overFrom is PageRangeValidationResult.Invalid)
        assertTrue((overFrom as PageRangeValidationResult.Invalid).fromError)

        val overTo = validateDocumentPageRange("1", "15", totalPages = 10, required = true)
        assertTrue(overTo is PageRangeValidationResult.Invalid)
        assertTrue((overTo as PageRangeValidationResult.Invalid).toError)

        val inverted = validateDocumentPageRange("8", "3", totalPages = 10, required = true)
        assertTrue(inverted is PageRangeValidationResult.Invalid)

        val valid = validateDocumentPageRange("2", "10", totalPages = 10, required = true)
        assertEquals(PageRangeValidationResult.Valid(2, 10), valid)

        val subjectScope = validateDocumentPageRange("", "", totalPages = null, required = false)
        assertEquals(PageRangeValidationResult.Valid(null, null), subjectScope)
    }

    @Test
    fun `formatFlashcardReviewInterval formats Vietnamese intervals clearly`() {
        assertEquals("Ôn lại hôm nay", formatFlashcardReviewInterval(0))
        assertEquals("Ôn lại sau 1 ngày", formatFlashcardReviewInterval(1))
        assertEquals("Ôn lại sau 4 ngày", formatFlashcardReviewInterval(4))
        assertEquals("Ôn lại sau 1 tháng", formatFlashcardReviewInterval(30))
        assertEquals("Ôn lại sau 1 năm", formatFlashcardReviewInterval(365))
    }
}

private class FakeQuizRepo : QuizRepository {
    var lastSubmittedAnswers: Map<String, Int?>? = null

    override suspend fun listQuizzes(documentId: String?, subjectId: String?, page: Int, size: Int) = AppResult.Success(emptyList<QuizSummary>())
    override suspend fun getQuizDetail(quizId: String) = AppResult.Success(
        QuizDetail(
            id = quizId,
            title = "Test Quiz",
            subjectId = null,
            subjectName = null,
            documentId = "doc-1",
            documentTitle = "Doc 1",
            difficulty = QuizDifficulty.MEDIUM,
            questionCount = 2,
            pageFrom = null,
            pageTo = null,
            modelName = "test",
            createdAt = "",
            questions = listOf(
                QuizQuestion("q1", 1, QuizQuestionType.MCQ, "Q1?", listOf("A", "B", "C", "D"), "doc-1", "Doc 1", 3),
                QuizQuestion("q2", 2, QuizQuestionType.TRUE_FALSE, "Q2?", listOf("Đúng", "Sai"), "doc-1", "Doc 1", 5)
            )
        )
    )
    override suspend fun checkQuestionAnswer(quizId: String, questionId: String, selectedOptionIndex: Int) = AppResult.Success(
        QuizQuestionCheckFeedback(
            questionId = questionId,
            selectedOptionIndex = selectedOptionIndex,
            correctOptionIndex = 1,
            isCorrect = selectedOptionIndex == 1,
            explanation = "Giải thích chi tiết từ trang 3.",
            sourceDocumentId = "doc-1",
            sourceDocumentName = "Doc 1",
            sourcePageNumber = 3,
            sourceExcerpt = "Trích đoạn nguồn"
        )
    )
    override suspend fun generateQuiz(documentId: String?, subjectId: String?, title: String?, questionCount: Int, difficulty: QuizDifficulty, pageFrom: Int?, pageTo: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteQuiz(quizId: String) = AppResult.Success(Unit)
    override suspend fun startAttempt(quizId: String) = AppResult.Success(
        QuizAttemptSummary("att-1", quizId, "Test Quiz", 0.0, 2, 0, 0, "IN_PROGRESS", "", null)
    )
    override suspend fun listQuizAttempts(quizId: String) = AppResult.Success(emptyList<QuizAttemptSummary>())
    override suspend fun submitAttempt(attemptId: String, answers: Map<String, Int?>, durationSeconds: Int): AppResult<QuizAttemptResult> {
        lastSubmittedAnswers = answers
        return AppResult.Success(
            QuizAttemptResult(attemptId, "quiz-1", "Test Quiz", 100.0, 2, 2, durationSeconds, "COMPLETED", "", "", emptyList())
        )
    }
    override suspend fun getAttemptResult(attemptId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun listWrongQuestions(documentId: String?, subjectId: String?, limit: Int) = AppResult.Success(emptyList<WrongQuestionItem>())
    override suspend fun createWrongPracticeQuiz(documentId: String?, subjectId: String?, maxQuestions: Int) = AppResult.Error(AppError.Unknown())
}

private class FakeFlashcardRepo : FlashcardRepository {
    var lastRating: FlashcardReviewRating? = null
    var lastUpdatedFront: String? = null
    var lastUpdatedDeckTitle: String? = null
    private val sampleCard = FlashcardItem(
        id = "c1",
        deckId = "d1",
        deckTitle = "Deck 1",
        frontText = "ACID là gì?",
        backText = "Atomicity, Consistency, Isolation, Durability",
        hint = "4 tính chất giao dịch",
        sourceDocumentId = "doc-1",
        sourceDocumentName = "CSDL",
        sourcePageNumber = 7,
        sourceMessageId = null,
        easeFactor = 2.5,
        intervalDays = 0,
        repetitions = 0,
        nextReviewAt = "2026-12-12T00:00:00Z",
        lastReviewedAt = null,
        isDue = true,
        previewIntervals = mapOf(
            FlashcardReviewRating.AGAIN to 1,
            FlashcardReviewRating.HARD to 1,
            FlashcardReviewRating.GOOD to 1,
            FlashcardReviewRating.EASY to 4
        ),
        createdAt = ""
    )

    override suspend fun listDecks(documentId: String?, subjectId: String?, page: Int, size: Int) = AppResult.Success(emptyList<FlashcardDeckSummary>())
    override suspend fun getDeckDetail(deckId: String) = AppResult.Success(
        FlashcardDeckDetail(
            id = deckId,
            title = "Deck 1",
            description = null,
            subjectId = null,
            subjectName = null,
            documentId = "doc-1",
            documentTitle = "CSDL",
            totalCards = 1,
            dueCards = 1,
            masteredCards = 0,
            createdAt = "",
            updatedAt = "",
            cards = listOf(sampleCard)
        )
    )
    override suspend fun createDeck(title: String, description: String?, documentId: String?, subjectId: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateDeck(deckId: String, title: String?, description: String?): AppResult<FlashcardDeckDetail> {
        lastUpdatedDeckTitle = title
        return AppResult.Success(
            FlashcardDeckDetail(
                id = deckId,
                title = title ?: "Deck 1",
                description = description,
                subjectId = null,
                subjectName = null,
                documentId = "doc-1",
                documentTitle = "CSDL",
                totalCards = 1,
                dueCards = 1,
                masteredCards = 0,
                createdAt = "",
                updatedAt = "",
                cards = listOf(sampleCard)
            )
        )
    }
    override suspend fun generateDeck(documentId: String?, subjectId: String?, title: String?, cardCount: Int, pageFrom: Int?, pageTo: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun createFromMessage(messageId: String, deckId: String?, maxCards: Int) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDeck(deckId: String) = AppResult.Success(Unit)
    override suspend fun addCard(deckId: String, frontText: String, backText: String, hint: String?, sourceDocumentId: String?, sourcePageNumber: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateCard(cardId: String, frontText: String, backText: String, hint: String?): AppResult<FlashcardItem> {
        lastUpdatedFront = frontText
        return AppResult.Success(sampleCard.copy(frontText = frontText, backText = backText, hint = hint))
    }
    override suspend fun deleteCard(cardId: String) = AppResult.Success(Unit)
    override suspend fun getDueCards(deckId: String?, subjectId: String?, documentId: String?, limit: Int) = AppResult.Success(
        DueFlashcardsQueue(1, listOf(sampleCard))
    )
    override suspend fun reviewCard(cardId: String, rating: FlashcardReviewRating): AppResult<FlashcardItem> {
        lastRating = rating
        return AppResult.Success(sampleCard.copy(intervalDays = 1, repetitions = 1, isDue = false))
    }
}
