package com.studymind.backend.activelearning

import com.studymind.backend.ai.llm.LlmGenerationOptions
import com.studymind.backend.ai.llm.LlmMessage
import com.studymind.backend.ai.llm.LlmResult
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.enums.StudyMode
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.flashcard.repository.FlashcardDeckRepository
import com.studymind.backend.flashcard.repository.FlashcardRepository
import com.studymind.backend.flashcard.repository.FlashcardReviewLogRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.quiz.repository.QuizAttemptAnswerRepository
import com.studymind.backend.quiz.repository.QuizAttemptRepository
import com.studymind.backend.quiz.repository.QuizQuestionRepository
import com.studymind.backend.quiz.repository.QuizRepository
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(
    TestDatabaseConnectionGuardConfig::class,
    ActiveLearningIntegrationTest.FakeAiBeansConfig::class
)
@TestPropertySource(
    properties = [
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVm",
        "app.security.jwt.issuer=studymind",
        "app.security.jwt.audience=studymind-api",
        "app.security.jwt.access-token-expiration=15m",
        "app.security.jwt.refresh-token-expiration=7d",
        "app.security.cors.allowed-origins=http://localhost:3000",
        "app.document.processing.auto-process-on-upload=false",
        "app.document.processing.recovery-enabled=false",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class ActiveLearningIntegrationTest {

    class FakeLlmService : LlmService {
        var nextResult: LlmResult = LlmResult("{}", "fake-llm")
        override fun generate(messages: List<LlmMessage>): LlmResult = nextResult
        override fun generate(messages: List<LlmMessage>, options: LlmGenerationOptions): LlmResult = nextResult
    }

    class FakeVectorStoreService : VectorStoreService {
        var chunksByDoc: MutableMap<UUID, List<DocumentChunk>> = mutableMapOf()
        override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) {}
        override fun verifyDocumentVersionChunkCount(documentId: UUID, userId: UUID, processingVersion: Int, expectedCount: Int) {}
        override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) {}
        override fun deleteDocumentVectors(documentId: UUID, userId: UUID) {}
        override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long = 0L
        override fun searchMultiDocumentChunks(
            queryVector: FloatArray,
            userId: UUID,
            documentScopes: List<DocumentVectorScope>,
            topK: Int,
            similarityThreshold: Double
        ): List<RetrievedChunk> = emptyList()

        override fun getDocumentChunksOrdered(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            maxChunks: Int
        ): List<DocumentChunk> = chunksByDoc[documentId].orEmpty().take(maxChunks)
    }

    @TestConfiguration
    class FakeAiBeansConfig {
        @Bean
        @Primary
        fun fakeLlmService(): FakeLlmService = FakeLlmService()

        @Bean
        @Primary
        fun fakeVectorStoreService(): FakeVectorStoreService = FakeVectorStoreService()
    }

    companion object {
        @TempDir
        @JvmStatic
        lateinit var tempUploadDir: Path

        @DynamicPropertySource
        @JvmStatic
        fun registerStorageDir(registry: DynamicPropertyRegistry) {
            registry.add("app.storage.upload-dir") { tempUploadDir.toAbsolutePath().toString() }
        }
    }

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var refreshTokenRepository: RefreshTokenRepository
    @Autowired private lateinit var documentRepository: DocumentRepository
    @Autowired private lateinit var subjectRepository: SubjectRepository
    @Autowired private lateinit var chatSessionRepository: ChatSessionRepository
    @Autowired private lateinit var chatSessionDocumentRepository: ChatSessionDocumentRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var messageSourceRepository: MessageSourceRepository
    @Autowired private lateinit var quizAttemptAnswerRepository: QuizAttemptAnswerRepository
    @Autowired private lateinit var quizAttemptRepository: QuizAttemptRepository
    @Autowired private lateinit var quizQuestionRepository: QuizQuestionRepository
    @Autowired private lateinit var quizRepository: QuizRepository
    @Autowired private lateinit var flashcardReviewLogRepository: FlashcardReviewLogRepository
    @Autowired private lateinit var flashcardRepository: FlashcardRepository
    @Autowired private lateinit var flashcardDeckRepository: FlashcardDeckRepository
    @Autowired private lateinit var fakeLlmService: FakeLlmService
    @Autowired private lateinit var fakeVectorStoreService: FakeVectorStoreService

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        fakeVectorStoreService.chunksByDoc.clear()
        flashcardReviewLogRepository.deleteAll()
        flashcardRepository.deleteAll()
        flashcardDeckRepository.deleteAll()
        quizAttemptAnswerRepository.deleteAll()
        quizAttemptRepository.deleteAll()
        quizQuestionRepository.deleteAll()
        quizRepository.deleteAll()
        messageSourceRepository.deleteAll()
        chatMessageRepository.deleteAll()
        chatSessionDocumentRepository.deleteAll()
        chatSessionRepository.deleteAll()
        documentRepository.deleteAll()
        subjectRepository.deleteAll()
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
    }

    @Test
    fun `chat studyMode can be selected on creation, validated on patch, and updated cleanly`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-study-mode@studymind.dev")
        val doc = createReadyDocument(aliceId, "Thuật toán nâng cao")

        // Default studyMode when omitted should be QA
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc.id.toString()))))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.studyMode").value("QA"))

        val createRes = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentIds" to listOf(doc.id.toString()),
                            "title" to "Luyện tư duy Socratic",
                            "studyMode" to "SOCRATIC"
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.studyMode").value("SOCRATIC"))
            .andReturn()

        val convId = objectMapper.readTree(createRes.response.contentAsString).path("data").path("id").asString()

        // Empty PATCH body -> 400 validation error
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Blank title -> 400 validation error
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Update studyMode without title -> preserves existing title
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"studyMode":"EXAM_DRILL"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("Luyện tư duy Socratic"))
            .andExpect(jsonPath("$.data.studyMode").value("EXAM_DRILL"))

        // Update both title and studyMode -> persists and returns on GET detail
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Giải thích Feynman","studyMode":"FEYNMAN"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("Giải thích Feynman"))
            .andExpect(jsonPath("$.data.studyMode").value("FEYNMAN"))

        mockMvc.perform(
            get("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.studyMode").value("FEYNMAN"))
    }

    @Test
    fun `quiz full lifecycle with grading, wrong question bank, practice quiz, and ownership isolation`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-quiz@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-quiz@studymind.dev")
        val doc = createReadyDocument(aliceId, "Cơ sở dữ liệu")
        val docId = doc.id!!

        fakeVectorStoreService.chunksByDoc[docId] = listOf(
            DocumentChunk(
                pointId = UUID.randomUUID(),
                chunkId = "c1",
                documentId = docId,
                userId = aliceId,
                pageNumber = 7,
                chunkIndex = 0,
                processingVersion = 1,
                content = "ACID gồm 4 tính chất: Atomicity, Consistency, Isolation, Durability. B+ Tree được dùng phổ biến cho chỉ mục.",
                estimatedTokens = 30
            )
        )

        fakeLlmService.nextResult = LlmResult(
            modelName = "mock-quiz-llm",
            content = """
                {
                  "title": "Quiz ACID & Index",
                  "questions": [
                    {
                      "questionType": "MCQ",
                      "questionText": "Chữ A trong ACID đại diện cho tính chất nào?",
                      "options": ["Atomicity", "Availability", "Authentication", "Abstraction"],
                      "correctOptionIndex": 0,
                      "explanation": "ACID gồm Atomicity, Consistency, Isolation, Durability.",
                      "sourceRef": 1,
                      "sourcePageNumber": 7,
                      "sourceExcerpt": "ACID gồm 4 tính chất: Atomicity, Consistency, Isolation, Durability."
                    },
                    {
                      "questionType": "TRUE_FALSE",
                      "questionText": "B+ Tree được dùng phổ biến cho chỉ mục cơ sở dữ liệu.",
                      "options": ["Đúng", "Sai"],
                      "correctOptionIndex": 0,
                      "explanation": "Đúng theo trang 7.",
                      "sourceRef": 1,
                      "sourcePageNumber": 7
                    }
                  ]
                }
            """.trimIndent()
        )

        val genRes = mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentId" to docId.toString(),
                            "questionCount" to 5,
                            "difficulty" to "MEDIUM"
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.title").value("Quiz ACID & Index"))
            .andExpect(jsonPath("$.data.questions.length()").value(2))
            .andExpect(jsonPath("$.data.questions[0].sourcePageNumber").value(7))
            .andReturn()

        val quizData = objectMapper.readTree(genRes.response.contentAsString).path("data")
        val quizId = quizData.path("id").asString()
        val q1Id = quizData.path("questions").get(0).path("id").asString()
        val q2Id = quizData.path("questions").get(1).path("id").asString()

        // Bob cannot view Alice's quiz
        mockMvc.perform(
            get("/api/v1/quizzes/$quizId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        // Instant check single question (wrong answer -> returns explanation & verified sourcePageNumber)
        mockMvc.perform(
            post("/api/v1/quizzes/$quizId/questions/$q1Id/check")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"selectedOptionIndex":1}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.isCorrect").value(false))
            .andExpect(jsonPath("$.data.correctOptionIndex").value(0))
            .andExpect(jsonPath("$.data.sourcePageNumber").value(7))

        // Instant check with correct option -> isCorrect = true
        mockMvc.perform(
            post("/api/v1/quizzes/$quizId/questions/$q1Id/check")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"selectedOptionIndex":0}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.isCorrect").value(true))

        // Instant check with out-of-bounds option -> 400 validation error
        mockMvc.perform(
            post("/api/v1/quizzes/$quizId/questions/$q1Id/check")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"selectedOptionIndex":9}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Bob cannot instant-check Alice's quiz question
        mockMvc.perform(
            post("/api/v1/quizzes/$quizId/questions/$q1Id/check")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"selectedOptionIndex":0}""")
        ).andExpect(status().isNotFound)

        // Start attempt
        val startRes = mockMvc.perform(
            post("/api/v1/quizzes/$quizId/attempts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
            .andReturn()

        val attemptId = objectMapper.readTree(startRes.response.contentAsString).path("data").path("id").asString()

        // Submit: q1 correct (0), q2 wrong (1) -> 50% score
        mockMvc.perform(
            post("/api/v1/quizzes/attempts/$attemptId/submit")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "durationSeconds" to 45,
                            "answers" to listOf(
                                mapOf("questionId" to q1Id, "selectedOptionIndex" to 0),
                                mapOf("questionId" to q2Id, "selectedOptionIndex" to 1)
                            )
                        )
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.score").value(50.0))
            .andExpect(jsonPath("$.data.correctCount").value(1))
            .andExpect(jsonPath("$.data.answers[1].isCorrect").value(false))
            .andExpect(jsonPath("$.data.answers[1].sourcePageNumber").value(7))

        // Wrong question bank should contain q2
        mockMvc.perform(
            get("/api/v1/quizzes/wrong-questions")
                .param("documentId", docId.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].questionId").value(q2Id))

        // Create wrong practice quiz instantly (no LLM call)
        mockMvc.perform(
            post("/api/v1/quizzes/wrong-questions/practice")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentId" to docId.toString())))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.questionCount").value(1))

        // Re-submitting already completed attempt -> 409 QUIZ_409_COMPLETED
        mockMvc.perform(
            post("/api/v1/quizzes/attempts/$attemptId/submit")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"durationSeconds":10,"answers":[]}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("QUIZ_409_COMPLETED"))

        // Attempt history & attempt detail endpoints
        mockMvc.perform(
            get("/api/v1/quizzes/$quizId/attempts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(1))

        mockMvc.perform(
            get("/api/v1/quizzes/attempts/$attemptId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.score").value(50.0))

        // Retake quiz and answer q2 correctly -> wrong question bank becomes empty
        val attempt2Res = mockMvc.perform(
            post("/api/v1/quizzes/$quizId/attempts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isCreated).andReturn()
        val attempt2Id = objectMapper.readTree(attempt2Res.response.contentAsString).path("data").path("id").asString()

        mockMvc.perform(
            post("/api/v1/quizzes/attempts/$attempt2Id/submit")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "durationSeconds" to 20,
                            "answers" to listOf(
                                mapOf("questionId" to q1Id, "selectedOptionIndex" to 0),
                                mapOf("questionId" to q2Id, "selectedOptionIndex" to 0)
                            )
                        )
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.score").value(100.0))

        mockMvc.perform(
            get("/api/v1/quizzes/wrong-questions")
                .param("documentId", docId.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(0))

        // Practice quiz when wrong-question bank is empty -> 422 QUIZ_422_EMPTY_SOURCE
        mockMvc.perform(
            post("/api/v1/quizzes/wrong-questions/practice")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentId" to docId.toString())))
        )
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.code").value("QUIZ_422_EMPTY_SOURCE"))

        // Delete quiz -> 204 and subsequent GET -> 404
        mockMvc.perform(
            delete("/api/v1/quizzes/$quizId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            get("/api/v1/quizzes/$quizId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNotFound)
    }

    @Test
    fun `quiz generation validates inputs, rejects non-ready scopes, and supports subject-level generation`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-quiz-scope@studymind.dev")
        val emptySubject = createSubject(aliceId, "Môn chưa có tài liệu")
        val readySubject = createSubject(aliceId, "Hệ điều hành")
        val processingDoc = createDocument(aliceId, "Đang xử lý", DocumentStatus.PROCESSING, emptySubject)
        val readyDoc = createDocument(aliceId, "Chương Deadlock", DocumentStatus.READY, readySubject)

        // Missing both documentId and subjectId -> 400
        mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"questionCount":5,"difficulty":"EASY"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // pageFrom > pageTo -> 400
        mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentId" to readyDoc.id.toString(),
                            "questionCount" to 5,
                            "pageFrom" to 10,
                            "pageTo" to 5
                        )
                    )
                )
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Non-READY document -> 409 DOC_409_NOT_READY
        mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("documentId" to processingDoc.id.toString(), "questionCount" to 5)
                    )
                )
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DOC_409_NOT_READY"))

        // Subject with no READY documents -> 409 DOC_409_NOT_READY
        mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("subjectId" to emptySubject.id.toString(), "questionCount" to 5)
                    )
                )
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DOC_409_NOT_READY"))

        // Subject-level generation succeeds with READY doc chunks
        val readyDocId = readyDoc.id!!
        fakeVectorStoreService.chunksByDoc[readyDocId] = listOf(
            DocumentChunk(
                pointId = UUID.randomUUID(),
                chunkId = "os-1",
                documentId = readyDocId,
                userId = aliceId,
                pageNumber = 2,
                chunkIndex = 0,
                processingVersion = 1,
                content = "Deadlock xảy ra khi thỏa mãn 4 điều kiện Coffman.",
                estimatedTokens = 15
            )
        )
        fakeLlmService.nextResult = LlmResult(
            modelName = "mock-subject-quiz",
            content = """
                {
                  "title": "Ôn tập Hệ điều hành",
                  "questions": [
                    {
                      "questionType": "MCQ",
                      "questionText": "Có bao nhiêu điều kiện Coffman gây ra Deadlock?",
                      "options": ["2", "3", "4", "5"],
                      "correctOptionIndex": 2,
                      "explanation": "Có 4 điều kiện Coffman.",
                      "sourceRef": 1,
                      "sourcePageNumber": 2
                    }
                  ]
                }
            """.trimIndent()
        )

        mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("subjectId" to readySubject.id.toString(), "questionCount" to 5, "difficulty" to "HARD")
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.subjectId").value(readySubject.id.toString()))
            .andExpect(jsonPath("$.data.subjectName").value("Hệ điều hành"))

        mockMvc.perform(
            get("/api/v1/quizzes")
                .param("subjectId", readySubject.id.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(1))
    }

    @Test
    fun `flashcards generation, creation from chat message, due queue, and SM-2 review`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-fc@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-fc@studymind.dev")
        val doc = createReadyDocument(aliceId, "Mạng máy tính")

        val session = chatSessionRepository.saveAndFlush(
            ChatSession(user = userRepository.getReferenceById(aliceId), title = "TCP vs UDP", studyMode = StudyMode.QA)
        )
        val userMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(session = session, role = MessageRole.USER, content = "TCP khác UDP ở điểm nào?", messageOrder = 1)
        )
        val assistantMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = "TCP hướng kết nối, tin cậy (three-way handshake), còn UDP phi kết nối, độ trễ thấp [1].",
                messageOrder = 2,
                modelName = "mock-rag"
            )
        )
        messageSourceRepository.saveAndFlush(
            MessageSource(
                message = assistantMsg,
                document = doc,
                qdrantPointId = UUID.randomUUID(),
                documentName = doc.title,
                pageNumber = 22,
                excerpt = "TCP hướng kết nối...",
                relevanceScore = 0.88,
                processingVersion = 1,
                sourceOrder = 1
            )
        )

        // Creating flashcards from USER message is rejected (400)
        mockMvc.perform(
            post("/api/v1/flashcards/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to userMsg.id.toString(), "maxCards" to 2)))
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Bob cannot create flashcards from Alice's message (404)
        mockMvc.perform(
            post("/api/v1/flashcards/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to assistantMsg.id.toString(), "maxCards" to 2)))
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("CHAT_404_MESSAGE"))

        fakeLlmService.nextResult = LlmResult(
            modelName = "mock-fc-llm",
            content = """
                {
                  "cards": [
                    {
                      "frontText": "Sự khác biệt chính giữa TCP và UDP là gì?",
                      "backText": "TCP hướng kết nối và đảm bảo độ tin cậy; UDP phi kết nối và ưu tiên độ trễ thấp.",
                      "hint": "3-way handshake"
                    }
                  ]
                }
            """.trimIndent()
        )

        val fromMsgRes = mockMvc.perform(
            post("/api/v1/flashcards/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("messageId" to assistantMsg.id.toString(), "maxCards" to 2)
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.createdCards.length()").value(1))
            .andExpect(jsonPath("$.data.createdCards[0].sourcePageNumber").value(22))
            .andReturn()

        val cardId = objectMapper.readTree(fromMsgRes.response.contentAsString)
            .path("data").path("createdCards").get(0).path("id").asString()

        // Due queue contains 1 card
        mockMvc.perform(
            get("/api/v1/flashcards/due")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalDueCount").value(1))

        // Bob cannot review Alice's card
        mockMvc.perform(
            post("/api/v1/flashcards/cards/$cardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"GOOD"}""")
        ).andExpect(status().isNotFound)

        // Alice reviews with GOOD -> intervalDays = 1, repetitions = 1, no longer due immediately
        mockMvc.perform(
            post("/api/v1/flashcards/cards/$cardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"GOOD"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.intervalDays").value(1))
            .andExpect(jsonPath("$.data.repetitions").value(1))
            .andExpect(jsonPath("$.data.isDue").value(false))

        // Due queue now empty
        mockMvc.perform(
            get("/api/v1/flashcards/due")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalDueCount").value(0))

        // Delete card cleanly
        mockMvc.perform(
            delete("/api/v1/flashcards/cards/$cardId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)
    }

    @Test
    fun `flashcards manual CRUD, subject generation, all SM-2 ratings, and due queue filters`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-fc-crud@studymind.dev")
        val subject = createSubject(aliceId, "Cấu trúc dữ liệu")
        val doc = createDocument(aliceId, "Cây cân bằng AVL", DocumentStatus.READY, subject)
        val docId = doc.id!!

        // Create manual deck
        val createDeckRes = mockMvc.perform(
            post("/api/v1/flashcards/decks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "title" to "Bộ thẻ AVL thủ công",
                            "description" to "Ghi chú ôn thi",
                            "documentId" to docId.toString()
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.title").value("Bộ thẻ AVL thủ công"))
            .andExpect(jsonPath("$.data.subjectId").value(subject.id.toString()))
            .andReturn()
        val deckId = objectMapper.readTree(createDeckRes.response.contentAsString).path("data").path("id").asString()

        // Rename deck & reject blank title
        mockMvc.perform(
            patch("/api/v1/flashcards/decks/$deckId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        mockMvc.perform(
            patch("/api/v1/flashcards/decks/$deckId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"AVL & Red-Black Tree","description":"Cập nhật mô tả"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("AVL & Red-Black Tree"))

        // Add manual card & edit card
        val addCardRes = mockMvc.perform(
            post("/api/v1/flashcards/decks/$deckId/cards")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "frontText" to "Độ phức tạp tìm kiếm của cây AVL?",
                            "backText" to "O(log n)",
                            "hint" to "Cây cân bằng",
                            "sourcePageNumber" to 12
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.previewIntervals.AGAIN").exists())
            .andExpect(jsonPath("$.data.previewIntervals.HARD").exists())
            .andExpect(jsonPath("$.data.previewIntervals.GOOD").exists())
            .andExpect(jsonPath("$.data.previewIntervals.EASY").exists())
            .andReturn()
        val cardId = objectMapper.readTree(addCardRes.response.contentAsString).path("data").path("id").asString()

        mockMvc.perform(
            patch("/api/v1/flashcards/cards/$cardId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"frontText":"Độ phức tạp tìm kiếm trung bình và xấu nhất của cây AVL?","hint":"Chiều cao O(log n)"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.hint").value("Chiều cao O(log n)"))

        // Exercise SM-2 ratings: AGAIN (resets reps=0, ease=2.3, interval=1d), HARD (reps=1, interval=1d), GOOD (reps=2, interval=6d), EASY (reps=3)
        mockMvc.perform(
            post("/api/v1/flashcards/cards/$cardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"AGAIN"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.repetitions").value(0))
            .andExpect(jsonPath("$.data.intervalDays").value(1))
            .andExpect(jsonPath("$.data.easeFactor").value(2.3))
            .andExpect(jsonPath("$.data.isDue").value(false))

        mockMvc.perform(
            post("/api/v1/flashcards/cards/$cardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"HARD"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.repetitions").value(1))
            .andExpect(jsonPath("$.data.intervalDays").value(1))

        mockMvc.perform(
            post("/api/v1/flashcards/cards/$cardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"GOOD"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.repetitions").value(2))
            .andExpect(jsonPath("$.data.intervalDays").value(6))

        mockMvc.perform(
            post("/api/v1/flashcards/cards/$cardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"EASY"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.repetitions").value(3))

        // Subject-level AI deck generation & due queue filter by deckId / subjectId
        fakeVectorStoreService.chunksByDoc[docId] = listOf(
            DocumentChunk(
                pointId = UUID.randomUUID(),
                chunkId = "avl-1",
                documentId = docId,
                userId = aliceId,
                pageNumber = 4,
                chunkIndex = 0,
                processingVersion = 1,
                content = "Hệ số cân bằng (Balance Factor) của mỗi nút trong cây AVL nằm trong tập {-1, 0, 1}.",
                estimatedTokens = 20
            )
        )
        fakeLlmService.nextResult = LlmResult(
            modelName = "mock-subject-fc",
            content = """
                {
                  "title": "Flashcards CTDL",
                  "description": "Tổng hợp theo môn",
                  "cards": [
                    {
                      "frontText": "Balance Factor của nút trong cây AVL có giá trị nào?",
                      "backText": "Thuộc tập {-1, 0, 1}.",
                      "hint": "Chênh lệch chiều cao cây con",
                      "sourceRef": 1,
                      "sourcePageNumber": 4
                    }
                  ]
                }
            """.trimIndent()
        )

        val genDeckRes = mockMvc.perform(
            post("/api/v1/flashcards/decks/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("subjectId" to subject.id.toString(), "cardCount" to 5)))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.subjectId").value(subject.id.toString()))
            .andExpect(jsonPath("$.data.totalCards").value(1))
            .andReturn()
        val genDeckId = objectMapper.readTree(genDeckRes.response.contentAsString).path("data").path("id").asString()

        mockMvc.perform(
            get("/api/v1/flashcards/due")
                .param("subjectId", subject.id.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalDueCount").value(1))

        mockMvc.perform(
            get("/api/v1/flashcards/due")
                .param("deckId", deckId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalDueCount").value(0))

        // Delete deck -> 204 and GET -> 404
        mockMvc.perform(
            delete("/api/v1/flashcards/decks/$genDeckId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            get("/api/v1/flashcards/decks/$genDeckId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNotFound)
    }

    private fun registerAndLogin(email: String): Pair<UUID, String> {
        val registerRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "email" to email,
                            "password" to "StrongPass@123",
                            "fullName" to "StudyMind Tester"
                        )
                    )
                )
        ).andExpect(status().isCreated).andReturn()
        val userId = UUID.fromString(
            objectMapper.readTree(registerRes.response.contentAsString).path("data").path("id").asString()
        )

        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "email" to email,
                            "password" to "StrongPass@123"
                        )
                    )
                )
        ).andExpect(status().isOk).andReturn()
        val token = objectMapper.readTree(loginRes.response.contentAsString).path("data").path("accessToken").asString()
        return userId to token
    }

    private fun createSubject(userId: UUID, name: String): Subject =
        subjectRepository.saveAndFlush(
            Subject(
                user = userRepository.getReferenceById(userId),
                name = name,
                description = "Môn học kiểm thử"
            )
        )

    private fun createReadyDocument(userId: UUID, title: String): Document =
        createDocument(userId, title, DocumentStatus.READY, null)

    private fun createDocument(
        userId: UUID,
        title: String,
        status: DocumentStatus,
        subject: Subject?
    ): Document =
        documentRepository.saveAndFlush(
            Document(
                user = userRepository.getReferenceById(userId),
                subject = subject,
                title = title,
                fileName = "${title.lowercase().replace(' ', '_')}.pdf",
                filePath = "test/${UUID.randomUUID()}.pdf",
                fileSize = 2048L,
                status = status,
                totalPages = 30,
                totalChunks = 10,
                processingVersion = 1,
                processedAt = if (status == DocumentStatus.READY) Instant.now() else null
            )
        )
}
