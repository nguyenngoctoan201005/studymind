package com.example.studymind_frontend.feature.study

import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.feature.flashcard.domain.model.*
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.practice.presentation.PracticeHubViewModel
import com.example.studymind_frontend.feature.practice.presentation.PracticeTab
import com.example.studymind_frontend.feature.quiz.domain.model.*
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import com.example.studymind_frontend.feature.study.data.remote.StudyApi
import com.example.studymind_frontend.feature.study.data.repository.StudyRepositoryImpl
import com.example.studymind_frontend.feature.study.domain.model.*
import com.example.studymind_frontend.feature.study.domain.repository.StudyRepository
import com.example.studymind_frontend.feature.subject.data.remote.SubjectApi
import com.example.studymind_frontend.feature.subject.data.repository.SubjectRepositoryImpl
import com.example.studymind_frontend.feature.subject.presentation.formatIsoDateForDisplay
import com.example.studymind_frontend.feature.subject.presentation.formatUtcMillisToIsoDate
import com.example.studymind_frontend.feature.subject.presentation.parseIsoDateToUtcMillis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class StudyAndSubjectGroup3Test {

    private lateinit var server: MockWebServer
    private lateinit var studyRepository: StudyRepositoryImpl
    private lateinit var subjectRepository: SubjectRepositoryImpl

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = true
    }

    private val testDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        studyRepository = StudyRepositoryImpl(retrofit.create(StudyApi::class.java), testDispatchers, json)
        subjectRepository = SubjectRepositoryImpl(retrofit.create(SubjectApi::class.java), testDispatchers, json)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `StudyRepositoryImpl parses full study dashboard response cleanly`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "success": true,
                      "data": {
                        "streakDays": 4,
                        "longestStreakDays": 7,
                        "todayMinutes": 35,
                        "weeklyMinutes": 140,
                        "weeklyTargetMinutes": 240,
                        "todayFlashcardsReviewed": 12,
                        "todayQuizzesCompleted": 2,
                        "dueFlashcardsCount": 5,
                        "wrongQuestionsCount": 3,
                        "last7Days": [
                          {"date":"2026-12-13","dayLabel":"CN","minutes":35,"flashcardsReviewed":12,"quizzesCompleted":2,"readingUpdates":3,"active":true}
                        ],
                        "continueReading": [
                          {"documentId":"doc-1","title":"Giải tích 1","subjectId":"sub-1","subjectName":"Toán","lastReadPage":12,"totalPages":40,"readingProgressPercent":30,"lastOpenedAt":"2026-12-13T10:00:00Z"}
                        ],
                        "upcomingExams": [
                          {"subjectId":"sub-1","subjectName":"Toán","examDate":"2026-12-20","daysUntilExam":7,"documentCount":2,"avgReadingPercent":55,"avgQuizScore":82.5,"masteredCards":8,"totalCards":12}
                        ],
                        "subjectProgress": [
                          {"subjectId":"sub-1","subjectName":"Toán","examDate":"2026-12-20","daysUntilExam":7,"targetWeeklyMinutes":240,"documentCount":2,"avgReadingPercent":55,"completedQuizAttempts":3,"avgQuizScore":82.5,"totalCards":12,"dueCards":4,"masteredCards":8}
                        ]
                      }
                    }
                    """.trimIndent()
                )
        )

        val result = studyRepository.getDashboard(zoneId = "Asia/Ho_Chi_Minh")
        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals(4, data.streakDays)
        assertEquals(7, data.longestStreakDays)
        assertEquals(140, data.weeklyMinutes)
        assertEquals(1, data.continueReading.size)
        assertEquals(12, data.continueReading.first().lastReadPage)
        assertEquals(1, data.upcomingExams.size)
        assertEquals(7L, data.upcomingExams.first().daysUntilExam)

        val recorded = server.takeRequest()
        assertEquals("/api/v1/study/dashboard?zoneId=Asia%2FHo_Chi_Minh", recorded.path)
    }

    @Test
    fun `SubjectRepositoryImpl sends examDate, clearExamDate and parses daysUntilExam`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """
                    {
                      "success": true,
                      "data": {
                        "id": "sub-1",
                        "name": "Cơ sở dữ liệu",
                        "description": "Học kỳ 1",
                        "documentCount": 0,
                        "createdAt": "2026-12-13T00:00:00Z",
                        "updatedAt": "2026-12-13T00:00:00Z",
                        "examDate": "2026-12-28",
                        "daysUntilExam": 15,
                        "targetWeeklyMinutes": 300
                      }
                    }
                    """.trimIndent()
                )
        )

        val created = subjectRepository.createSubject(
            name = "Cơ sở dữ liệu",
            description = "Học kỳ 1",
            examDate = "2026-12-28",
            targetWeeklyMinutes = 300
        )
        assertTrue(created is AppResult.Success)
        val subject = (created as AppResult.Success).data
        assertEquals("2026-12-28", subject.examDate)
        assertEquals(15L, subject.daysUntilExam)
        assertEquals(300, subject.targetWeeklyMinutes)

        val createReq = server.takeRequest()
        assertTrue(createReq.body.readUtf8().contains("\"examDate\":\"2026-12-28\""))

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "success": true,
                      "data": {
                        "id": "sub-1",
                        "name": "Cơ sở dữ liệu",
                        "description": "Học kỳ 1",
                        "documentCount": 0,
                        "createdAt": "2026-12-13T00:00:00Z",
                        "updatedAt": "2026-12-13T00:05:00Z",
                        "examDate": null,
                        "daysUntilExam": null,
                        "targetWeeklyMinutes": 180
                      }
                    }
                    """.trimIndent()
                )
        )

        val updated = subjectRepository.updateSubject(
            id = "sub-1",
            name = "Cơ sở dữ liệu",
            description = "Học kỳ 1",
            examDate = null,
            clearExamDate = true,
            targetWeeklyMinutes = 180
        )
        assertTrue(updated is AppResult.Success)
        assertEquals(null, (updated as AppResult.Success).data.examDate)

        val patchReq = server.takeRequest()
        assertTrue(patchReq.body.readUtf8().contains("\"clearExamDate\":true"))
    }

    @Test
    fun `PracticeHubViewModel defaults to OVERVIEW tab and loads dashboard with decks and quizzes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val vm = PracticeHubViewModel(
                flashcardRepository = StubFlashcardRepository(),
                quizRepository = StubQuizRepository(),
                studyRepository = StubStudyRepository()
            )
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(PracticeTab.OVERVIEW, state.selectedTab)
            assertNotNull(state.dashboard)
            assertEquals(3, state.dashboard?.streakDays)
            assertEquals(6L, state.totalDueCards)
            assertEquals(2, state.wrongQuestionsCount)

            vm.onSelectTab(PracticeTab.QUIZZES)
            assertEquals(PracticeTab.QUIZZES, vm.uiState.value.selectedTab)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `Exam date UTC helpers roundtrip cleanly`() {
        val iso = "2026-12-25"
        val millis = parseIsoDateToUtcMillis(iso)
        assertNotNull(millis)
        assertEquals(iso, formatUtcMillisToIsoDate(millis!!))
        assertEquals("25/12/2026", formatIsoDateForDisplay(iso))
    }
}

private class StubStudyRepository : StudyRepository {
    override suspend fun getDashboard(zoneId: String?): AppResult<StudyDashboard> = AppResult.Success(
        StudyDashboard(
            streakDays = 3,
            longestStreakDays = 5,
            todayMinutes = 25,
            weeklyMinutes = 120,
            weeklyTargetMinutes = 180,
            todayFlashcardsReviewed = 8,
            todayQuizzesCompleted = 1,
            dueFlashcardsCount = 6,
            wrongQuestionsCount = 2,
            last7Days = emptyList(),
            continueReading = emptyList(),
            upcomingExams = emptyList(),
            subjectProgress = emptyList()
        )
    )
}

private class StubFlashcardRepository : FlashcardRepository {
    override suspend fun listDecks(documentId: String?, subjectId: String?, page: Int, size: Int) = AppResult.Success(emptyList<FlashcardDeckSummary>())
    override suspend fun getDeckDetail(deckId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun createDeck(title: String, description: String?, documentId: String?, subjectId: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateDeck(deckId: String, title: String?, description: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun generateDeck(documentId: String?, subjectId: String?, title: String?, cardCount: Int, pageFrom: Int?, pageTo: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun createFromMessage(messageId: String, deckId: String?, maxCards: Int) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDeck(deckId: String) = AppResult.Success(Unit)
    override suspend fun addCard(deckId: String, frontText: String, backText: String, hint: String?, sourceDocumentId: String?, sourcePageNumber: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateCard(cardId: String, frontText: String, backText: String, hint: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteCard(cardId: String) = AppResult.Success(Unit)
    override suspend fun getDueCards(deckId: String?, subjectId: String?, documentId: String?, limit: Int) = AppResult.Success(DueFlashcardsQueue(6L, emptyList()))
    override suspend fun reviewCard(cardId: String, rating: FlashcardReviewRating) = AppResult.Error(AppError.Unknown())
}

private class StubQuizRepository : QuizRepository {
    override suspend fun listQuizzes(documentId: String?, subjectId: String?, page: Int, size: Int) = AppResult.Success(emptyList<QuizSummary>())
    override suspend fun getQuizDetail(quizId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun checkQuestionAnswer(quizId: String, questionId: String, selectedOptionIndex: Int) = AppResult.Error(AppError.Unknown())
    override suspend fun generateQuiz(documentId: String?, subjectId: String?, title: String?, questionCount: Int, difficulty: QuizDifficulty, pageFrom: Int?, pageTo: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteQuiz(quizId: String) = AppResult.Success(Unit)
    override suspend fun startAttempt(quizId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun listQuizAttempts(quizId: String) = AppResult.Success(emptyList<QuizAttemptSummary>())
    override suspend fun submitAttempt(attemptId: String, answers: Map<String, Int?>, durationSeconds: Int) = AppResult.Error(AppError.Unknown())
    override suspend fun getAttemptResult(attemptId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun listWrongQuestions(documentId: String?, subjectId: String?, limit: Int) = AppResult.Success(
        listOf(
            WrongQuestionItem(
                questionId = "q1",
                quizId = "qz1",
                quizTitle = "Quiz 1",
                questionType = QuizQuestionType.MCQ,
                questionText = "Q1?",
                options = listOf("A", "B"),
                correctOptionIndex = 1,
                lastSelectedOptionIndex = 0,
                explanation = "Giải thích 1",
                sourceDocumentId = null,
                sourceDocumentName = null,
                sourcePageNumber = null,
                sourceExcerpt = null,
                wrongCount = 1,
                lastAnsweredAt = ""
            ),
            WrongQuestionItem(
                questionId = "q2",
                quizId = "qz1",
                quizTitle = "Quiz 1",
                questionType = QuizQuestionType.MCQ,
                questionText = "Q2?",
                options = listOf("A", "B"),
                correctOptionIndex = 1,
                lastSelectedOptionIndex = 0,
                explanation = "Giải thích 2",
                sourceDocumentId = null,
                sourceDocumentName = null,
                sourcePageNumber = null,
                sourceExcerpt = null,
                wrongCount = 1,
                lastAnsweredAt = ""
            )
        )
    )
    override suspend fun createWrongPracticeQuiz(documentId: String?, subjectId: String?, maxQuestions: Int) = AppResult.Error(AppError.Unknown())
}
