package com.example.studymind_frontend.feature.activelearning

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.data.repository.ChatRepositoryImpl
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.flashcard.data.remote.FlashcardAiApi
import com.example.studymind_frontend.feature.flashcard.data.remote.FlashcardApi
import com.example.studymind_frontend.feature.flashcard.data.repository.FlashcardRepositoryImpl
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardReviewRating
import com.example.studymind_frontend.feature.quiz.data.remote.QuizAiApi
import com.example.studymind_frontend.feature.quiz.data.remote.QuizApi
import com.example.studymind_frontend.feature.quiz.data.repository.QuizRepositoryImpl
import com.example.studymind_frontend.feature.quiz.domain.model.QuizDifficulty
import com.example.studymind_frontend.feature.quiz.domain.model.QuizQuestionType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class ActiveLearningRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var chatRepository: ChatRepositoryImpl
    private lateinit var quizRepository: QuizRepositoryImpl
    private lateinit var flashcardRepository: FlashcardRepositoryImpl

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

        chatRepository = ChatRepositoryImpl(
            chatApi = retrofit.create(ChatApi::class.java),
            chatAiApi = retrofit.create(ChatAiApi::class.java),
            dispatchers = testDispatchers,
            json = json
        )
        quizRepository = QuizRepositoryImpl(
            quizApi = retrofit.create(QuizApi::class.java),
            quizAiApi = retrofit.create(QuizAiApi::class.java),
            dispatchers = testDispatchers,
            json = json
        )
        flashcardRepository = FlashcardRepositoryImpl(
            flashcardApi = retrofit.create(FlashcardApi::class.java),
            flashcardAiApi = retrofit.create(FlashcardAiApi::class.java),
            dispatchers = testDispatchers,
            json = json
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `chat repository serializes studyMode on create and patch without sending null title`() = runBlocking {
        var createBody = ""
        var patchBody = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    request.method == "POST" && path == "/api/v1/conversations" -> {
                        createBody = request.body.readUtf8()
                        MockResponse().setResponseCode(201).setBody(SAMPLE_CONVERSATION_SOCRATIC)
                    }
                    request.method == "PATCH" && path == "/api/v1/conversations/conv-9" -> {
                        patchBody = request.body.readUtf8()
                        MockResponse().setResponseCode(200).setBody(SAMPLE_CONVERSATION_EXAM_DRILL)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val created = (chatRepository.createConversation(
            documentIds = listOf("doc-1"),
            title = "Ôn tập Deadlock",
            studyMode = StudyMode.SOCRATIC
        ) as AppResult.Success).data
        assertTrue("Expected studyMode=SOCRATIC in body: $createBody", createBody.contains("\"studyMode\":\"SOCRATIC\""))
        assertEquals(StudyMode.SOCRATIC, created.studyMode)

        val updated = (chatRepository.updateStudyMode("conv-9", StudyMode.EXAM_DRILL) as AppResult.Success).data
        assertTrue("Expected studyMode=EXAM_DRILL in patch: $patchBody", patchBody.contains("\"studyMode\":\"EXAM_DRILL\""))
        assertFalse("Expected title omitted from studyMode-only patch: $patchBody", patchBody.contains("\"title\""))
        assertEquals(StudyMode.EXAM_DRILL, updated.studyMode)
    }

    @Test
    fun `quiz repository full HTTP contract covering generate, instant check, attempt, wrong bank, and error mapping`() = runBlocking {
        var generateBody = ""
        var submitBody = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    request.method == "POST" && path == "/api/v1/quizzes/generate" -> {
                        generateBody = request.body.readUtf8()
                        MockResponse().setResponseCode(201).setBody(SAMPLE_QUIZ_DETAIL)
                    }
                    request.method == "GET" && path.startsWith("/api/v1/quizzes?") ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_QUIZ_LIST)
                    request.method == "GET" && path == "/api/v1/quizzes/quiz-1" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_QUIZ_DETAIL)
                    request.method == "POST" && path == "/api/v1/quizzes/quiz-1/questions/q-1/check" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_QUIZ_CHECK)
                    request.method == "POST" && path == "/api/v1/quizzes/quiz-1/attempts" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_QUIZ_ATTEMPT_START)
                    request.method == "GET" && path == "/api/v1/quizzes/quiz-1/attempts" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_QUIZ_ATTEMPT_LIST)
                    request.method == "POST" && path == "/api/v1/quizzes/attempts/att-1/submit" -> {
                        submitBody = request.body.readUtf8()
                        MockResponse().setResponseCode(200).setBody(SAMPLE_QUIZ_ATTEMPT_RESULT)
                    }
                    request.method == "GET" && path == "/api/v1/quizzes/attempts/att-1" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_QUIZ_ATTEMPT_RESULT)
                    request.method == "GET" && path.startsWith("/api/v1/quizzes/wrong-questions") ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_WRONG_QUESTIONS)
                    request.method == "POST" && path == "/api/v1/quizzes/wrong-questions/practice" ->
                        MockResponse().setResponseCode(422).setBody(SAMPLE_QUIZ_EMPTY_ERROR)
                    request.method == "DELETE" && path == "/api/v1/quizzes/quiz-1" ->
                        MockResponse().setResponseCode(204)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val generated = (quizRepository.generateQuiz(
            documentId = "doc-1",
            subjectId = null,
            title = "Quiz OS",
            questionCount = 5,
            difficulty = QuizDifficulty.HARD,
            pageFrom = 1,
            pageTo = 5
        ) as AppResult.Success).data
        assertTrue(generateBody.contains("\"difficulty\":\"HARD\""))
        assertEquals("quiz-1", generated.id)
        assertEquals(2, generated.questions.size)
        // Verify sorted by questionOrder ascending
        assertEquals("q-1", generated.questions[0].id)
        assertEquals(QuizQuestionType.MCQ, generated.questions[0].questionType)
        assertEquals(QuizQuestionType.TRUE_FALSE, generated.questions[1].questionType)

        val listed = (quizRepository.listQuizzes(documentId = "doc-1") as AppResult.Success).data
        assertEquals(1, listed.size)
        assertEquals(85.0, listed.first().bestScore)

        val check = (quizRepository.checkQuestionAnswer("quiz-1", "q-1", 1) as AppResult.Success).data
        assertFalse(check.isCorrect)
        assertEquals(0, check.correctOptionIndex)
        assertEquals(3, check.sourcePageNumber)

        val attempt = (quizRepository.startAttempt("quiz-1") as AppResult.Success).data
        assertEquals("att-1", attempt.id)

        val attempts = (quizRepository.listQuizAttempts("quiz-1") as AppResult.Success).data
        assertEquals(1, attempts.size)
        assertEquals("att-1", attempts.first().id)

        val result = (quizRepository.submitAttempt(
            attemptId = "att-1",
            answers = mapOf("q-1" to 0, "q-2" to 1),
            durationSeconds = 42
        ) as AppResult.Success).data
        assertTrue(submitBody.contains("\"durationSeconds\":42"))
        assertEquals(50.0, result.score, 0.01)
        assertEquals(1, result.correctCount)
        assertEquals(2, result.answers.size)

        val fetchedResult = (quizRepository.getAttemptResult("att-1") as AppResult.Success).data
        assertEquals("att-1", fetchedResult.id)

        val wrong = (quizRepository.listWrongQuestions(documentId = "doc-1") as AppResult.Success).data
        assertEquals(1, wrong.size)
        assertEquals("q-2", wrong.first().questionId)

        val emptyErr = quizRepository.createWrongPracticeQuiz(documentId = "doc-1") as AppResult.Error
        assertTrue(emptyErr.error is AppError.Api)
        assertEquals(ApiErrorCode.QUIZ_SOURCE_EMPTY, (emptyErr.error as AppError.Api).errorCode)

        assertTrue(quizRepository.deleteQuiz("quiz-1") is AppResult.Success)
    }

    @Test
    fun `flashcard repository full HTTP contract covering decks, cards CRUD, from-message, due queue, and SM-2 review`() = runBlocking {
        var reviewBody = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    request.method == "POST" && path == "/api/v1/flashcards/decks" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_DECK_DETAIL)
                    request.method == "POST" && path == "/api/v1/flashcards/decks/generate" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_DECK_DETAIL)
                    request.method == "POST" && path == "/api/v1/flashcards/from-message" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_FROM_MESSAGE)
                    request.method == "GET" && path.startsWith("/api/v1/flashcards/decks?") ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_DECK_LIST)
                    request.method == "GET" && path == "/api/v1/flashcards/decks/deck-1" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_DECK_DETAIL)
                    request.method == "PATCH" && path == "/api/v1/flashcards/decks/deck-1" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_DECK_DETAIL)
                    request.method == "POST" && path == "/api/v1/flashcards/decks/deck-1/cards" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_CARD)
                    request.method == "PATCH" && path == "/api/v1/flashcards/cards/card-1" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_CARD)
                    request.method == "GET" && path.startsWith("/api/v1/flashcards/due") ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_DUE_QUEUE)
                    request.method == "POST" && path == "/api/v1/flashcards/cards/card-1/review" -> {
                        reviewBody = request.body.readUtf8()
                        MockResponse().setResponseCode(200).setBody(SAMPLE_CARD_REVIEWED)
                    }
                    request.method == "DELETE" && path == "/api/v1/flashcards/cards/card-1" ->
                        MockResponse().setResponseCode(204)
                    request.method == "DELETE" && path == "/api/v1/flashcards/decks/deck-1" ->
                        MockResponse().setResponseCode(204)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val createdDeck = (flashcardRepository.createDeck("Bộ thẻ Deadlock", "Mô tả", "doc-1", null) as AppResult.Success).data
        assertEquals("deck-1", createdDeck.id)
        assertEquals(1, createdDeck.cards.size)

        val generatedDeck = (flashcardRepository.generateDeck("doc-1", null, null, 8, 1, 3) as AppResult.Success).data
        assertEquals("deck-1", generatedDeck.id)

        val fromMsg = (flashcardRepository.createFromMessage("msg-1", null, 2) as AppResult.Success).data
        assertEquals("deck-1", fromMsg.deckId)
        assertEquals(1, fromMsg.createdCards.size)

        val decks = (flashcardRepository.listDecks(documentId = "doc-1") as AppResult.Success).data
        assertEquals(1, decks.size)
        assertEquals(1L, decks.first().dueCards)

        val detail = (flashcardRepository.getDeckDetail("deck-1") as AppResult.Success).data
        assertEquals(1L, detail.totalCards)

        val updatedDeck = (flashcardRepository.updateDeck("deck-1", "Bộ thẻ mới", "Mô tả mới") as AppResult.Success).data
        assertEquals("deck-1", updatedDeck.id)

        val added = (flashcardRepository.addCard("deck-1", "Mặt trước", "Mặt sau", "Gợi ý", "doc-1", 2) as AppResult.Success).data
        assertEquals("card-1", added.id)
        assertEquals(1, added.previewIntervals[FlashcardReviewRating.GOOD])
        assertEquals(4, added.previewIntervals[FlashcardReviewRating.EASY])

        val updated = (flashcardRepository.updateCard("card-1", "Mặt trước mới", "Mặt sau mới", null) as AppResult.Success).data
        assertEquals("card-1", updated.id)

        val due = (flashcardRepository.getDueCards(deckId = "deck-1") as AppResult.Success).data
        assertEquals(1L, due.totalDueCount)

        val reviewed = (flashcardRepository.reviewCard("card-1", FlashcardReviewRating.EASY) as AppResult.Success).data
        assertTrue(reviewBody.contains("\"rating\":\"EASY\""))
        assertEquals(4, reviewed.intervalDays)
        assertFalse(reviewed.isDue)

        assertTrue(flashcardRepository.deleteCard("card-1") is AppResult.Success)
        assertTrue(flashcardRepository.deleteDeck("deck-1") is AppResult.Success)
    }

    companion object {
        private val SAMPLE_CONVERSATION_SOCRATIC = """
            {
              "success": true,
              "message": "Created",
              "data": {
                "id": "conv-9",
                "title": "Ôn tập Deadlock",
                "studyMode": "SOCRATIC",
                "documentId": "doc-1",
                "documentIds": ["doc-1"],
                "documents": [{"id":"doc-1","title":"Hệ điều hành","fileName":"os.pdf","status":"READY","totalPages":12,"totalChunks":20}],
                "messageCount": 0,
                "createdAt": "2026-12-12T10:00:00Z",
                "updatedAt": "2026-12-12T10:00:00Z"
              }
            }
        """.trimIndent()

        private val SAMPLE_CONVERSATION_EXAM_DRILL = SAMPLE_CONVERSATION_SOCRATIC.replace("SOCRATIC", "EXAM_DRILL")

        private val SAMPLE_QUIZ_DETAIL = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "id": "quiz-1",
                "title": "Quiz OS",
                "documentId": "doc-1",
                "documentTitle": "Hệ điều hành",
                "difficulty": "HARD",
                "questionCount": 2,
                "pageFrom": 1,
                "pageTo": 5,
                "modelName": "openai/gpt-4o-mini",
                "createdAt": "2026-12-12T10:00:00Z",
                "questions": [
                  {
                    "id": "q-2",
                    "questionOrder": 2,
                    "questionType": "TRUE_FALSE",
                    "questionText": "Phân trang loại bỏ phân mảnh ngoài.",
                    "options": ["Đúng", "Sai"],
                    "sourceDocumentId": "doc-1",
                    "sourceDocumentName": "Hệ điều hành",
                    "sourcePageNumber": 3
                  },
                  {
                    "id": "q-1",
                    "questionOrder": 1,
                    "questionType": "MCQ",
                    "questionText": "Ai đề xuất thuật toán Banker?",
                    "options": ["Dijkstra", "Coffman", "Turing", "Knuth"],
                    "sourceDocumentId": "doc-1",
                    "sourceDocumentName": "Hệ điều hành",
                    "sourcePageNumber": 2
                  }
                ]
              }
            }
        """.trimIndent()

        private val SAMPLE_QUIZ_LIST = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "content": [
                  {
                    "id": "quiz-1",
                    "title": "Quiz OS",
                    "documentId": "doc-1",
                    "documentTitle": "Hệ điều hành",
                    "difficulty": "HARD",
                    "questionCount": 2,
                    "attemptCount": 2,
                    "bestScore": 85.0,
                    "createdAt": "2026-12-12T10:00:00Z"
                  }
                ],
                "page": 0,
                "size": 50,
                "totalElements": 1,
                "totalPages": 1,
                "first": true,
                "last": true
              }
            }
        """.trimIndent()

        private val SAMPLE_QUIZ_CHECK = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "questionId": "q-1",
                "selectedOptionIndex": 1,
                "correctOptionIndex": 0,
                "isCorrect": false,
                "explanation": "Edsger Dijkstra đề xuất thuật toán Banker.",
                "sourceDocumentId": "doc-1",
                "sourceDocumentName": "Hệ điều hành",
                "sourcePageNumber": 3,
                "sourceExcerpt": "Thuật toán Banker do Edsger Dijkstra đề xuất..."
              }
            }
        """.trimIndent()

        private val SAMPLE_QUIZ_ATTEMPT_START = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "id": "att-1",
                "quizId": "quiz-1",
                "quizTitle": "Quiz OS",
                "score": 0.0,
                "totalQuestions": 2,
                "correctCount": 0,
                "durationSeconds": 0,
                "status": "IN_PROGRESS",
                "startedAt": "2026-12-12T10:05:00Z"
              }
            }
        """.trimIndent()

        private val SAMPLE_QUIZ_ATTEMPT_LIST = """
            {
              "success": true,
              "message": "OK",
              "data": [
                {
                  "id": "att-1",
                  "quizId": "quiz-1",
                  "quizTitle": "Quiz OS",
                  "score": 50.0,
                  "totalQuestions": 2,
                  "correctCount": 1,
                  "durationSeconds": 42,
                  "status": "COMPLETED",
                  "startedAt": "2026-12-12T10:05:00Z",
                  "completedAt": "2026-12-12T10:05:42Z"
                }
              ]
            }
        """.trimIndent()

        private val SAMPLE_QUIZ_ATTEMPT_RESULT = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "id": "att-1",
                "quizId": "quiz-1",
                "quizTitle": "Quiz OS",
                "score": 50.0,
                "totalQuestions": 2,
                "correctCount": 1,
                "durationSeconds": 42,
                "status": "COMPLETED",
                "startedAt": "2026-12-12T10:05:00Z",
                "completedAt": "2026-12-12T10:05:42Z",
                "answers": [
                  {
                    "questionId": "q-1",
                    "questionOrder": 1,
                    "questionType": "MCQ",
                    "questionText": "Ai đề xuất thuật toán Banker?",
                    "options": ["Dijkstra", "Coffman", "Turing", "Knuth"],
                    "selectedOptionIndex": 0,
                    "correctOptionIndex": 0,
                    "isCorrect": true,
                    "explanation": "Đúng theo trang 2.",
                    "sourceDocumentId": "doc-1",
                    "sourceDocumentName": "Hệ điều hành",
                    "sourcePageNumber": 2
                  },
                  {
                    "questionId": "q-2",
                    "questionOrder": 2,
                    "questionType": "TRUE_FALSE",
                    "questionText": "Phân trang loại bỏ phân mảnh ngoài.",
                    "options": ["Đúng", "Sai"],
                    "selectedOptionIndex": 1,
                    "correctOptionIndex": 0,
                    "isCorrect": false,
                    "explanation": "Phân trang loại bỏ phân mảnh ngoài.",
                    "sourceDocumentId": "doc-1",
                    "sourceDocumentName": "Hệ điều hành",
                    "sourcePageNumber": 3
                  }
                ]
              }
            }
        """.trimIndent()

        private val SAMPLE_WRONG_QUESTIONS = """
            {
              "success": true,
              "message": "OK",
              "data": [
                {
                  "questionId": "q-2",
                  "quizId": "quiz-1",
                  "quizTitle": "Quiz OS",
                  "questionType": "TRUE_FALSE",
                  "questionText": "Phân trang loại bỏ phân mảnh ngoài.",
                  "options": ["Đúng", "Sai"],
                  "correctOptionIndex": 0,
                  "lastSelectedOptionIndex": 1,
                  "explanation": "Phân trang loại bỏ phân mảnh ngoài.",
                  "sourceDocumentId": "doc-1",
                  "sourceDocumentName": "Hệ điều hành",
                  "sourcePageNumber": 3,
                  "wrongCount": 1,
                  "lastAnsweredAt": "2026-12-12T10:05:42Z"
                }
              ]
            }
        """.trimIndent()

        private val SAMPLE_QUIZ_EMPTY_ERROR = """
            {
              "success": false,
              "code": "QUIZ_422_EMPTY_SOURCE",
              "message": "No wrong questions available to create a practice quiz",
              "status": 422,
              "path": "/api/v1/quizzes/wrong-questions/practice"
            }
        """.trimIndent()

        private val SAMPLE_CARD_OBJ = """
            {
              "id": "card-1",
              "deckId": "deck-1",
              "deckTitle": "Bộ thẻ Deadlock",
              "frontText": "TLB là viết tắt của gì?",
              "backText": "Translation Lookaside Buffer",
              "hint": "Bộ nhớ đệm CPU",
              "sourceDocumentId": "doc-1",
              "sourceDocumentName": "Hệ điều hành",
              "sourcePageNumber": 3,
              "easeFactor": 2.5,
              "intervalDays": 0,
              "repetitions": 0,
              "nextReviewAt": "2026-12-12T10:00:00Z",
              "isDue": true,
              "previewIntervals": {
                "AGAIN": 1,
                "HARD": 1,
                "GOOD": 1,
                "EASY": 4
              },
              "createdAt": "2026-12-12T10:00:00Z"
            }
        """.trimIndent()

        private val SAMPLE_CARD = """{"success": true, "message": "OK", "data": $SAMPLE_CARD_OBJ}"""

        private val SAMPLE_CARD_REVIEWED = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "id": "card-1",
                "deckId": "deck-1",
                "deckTitle": "Bộ thẻ Deadlock",
                "frontText": "TLB là viết tắt của gì?",
                "backText": "Translation Lookaside Buffer",
                "easeFactor": 2.6,
                "intervalDays": 4,
                "repetitions": 1,
                "nextReviewAt": "2026-12-16T10:00:00Z",
                "lastReviewedAt": "2026-12-12T10:10:00Z",
                "isDue": false,
                "previewIntervals": {
                  "AGAIN": 1,
                  "HARD": 5,
                  "GOOD": 6,
                  "EASY": 8
                },
                "createdAt": "2026-12-12T10:00:00Z"
              }
            }
        """.trimIndent()

        private val SAMPLE_DECK_DETAIL = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "id": "deck-1",
                "title": "Bộ thẻ Deadlock",
                "description": "Mô tả",
                "documentId": "doc-1",
                "documentTitle": "Hệ điều hành",
                "totalCards": 1,
                "dueCards": 1,
                "masteredCards": 0,
                "createdAt": "2026-12-12T10:00:00Z",
                "updatedAt": "2026-12-12T10:00:00Z",
                "cards": [$SAMPLE_CARD_OBJ]
              }
            }
        """.trimIndent()

        private val SAMPLE_DECK_LIST = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "content": [
                  {
                    "id": "deck-1",
                    "title": "Bộ thẻ Deadlock",
                    "documentId": "doc-1",
                    "documentTitle": "Hệ điều hành",
                    "totalCards": 1,
                    "dueCards": 1,
                    "masteredCards": 0,
                    "createdAt": "2026-12-12T10:00:00Z",
                    "updatedAt": "2026-12-12T10:00:00Z"
                  }
                ],
                "page": 0,
                "size": 50,
                "totalElements": 1,
                "totalPages": 1,
                "first": true,
                "last": true
              }
            }
        """.trimIndent()

        private val SAMPLE_FROM_MESSAGE = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "deckId": "deck-1",
                "deckTitle": "Bộ thẻ Deadlock",
                "createdCards": [$SAMPLE_CARD_OBJ]
              }
            }
        """.trimIndent()

        private val SAMPLE_DUE_QUEUE = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "totalDueCount": 1,
                "cards": [$SAMPLE_CARD_OBJ]
              }
            }
        """.trimIndent()
    }
}
