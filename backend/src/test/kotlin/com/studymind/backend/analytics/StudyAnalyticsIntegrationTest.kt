package com.studymind.backend.analytics

import com.studymind.backend.analytics.entity.DailyStudyStat
import com.studymind.backend.analytics.repository.DailyStudyStatRepository
import com.studymind.backend.analytics.service.StudyAnalyticsService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.flashcard.entity.Flashcard
import com.studymind.backend.flashcard.entity.FlashcardDeck
import com.studymind.backend.flashcard.repository.FlashcardDeckRepository
import com.studymind.backend.flashcard.repository.FlashcardRepository
import com.studymind.backend.flashcard.repository.FlashcardReviewLogRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.quiz.entity.Quiz
import com.studymind.backend.quiz.entity.QuizQuestion
import com.studymind.backend.quiz.enums.QuizDifficulty
import com.studymind.backend.quiz.enums.QuizQuestionType
import com.studymind.backend.quiz.repository.QuizAttemptAnswerRepository
import com.studymind.backend.quiz.repository.QuizAttemptRepository
import com.studymind.backend.quiz.repository.QuizQuestionRepository
import com.studymind.backend.quiz.repository.QuizRepository
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(TestDatabaseConnectionGuardConfig::class)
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
class StudyAnalyticsIntegrationTest {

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
    @Autowired private lateinit var studyAnalyticsService: StudyAnalyticsService
    @Autowired private lateinit var dailyStudyStatRepository: DailyStudyStatRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var refreshTokenRepository: RefreshTokenRepository
    @Autowired private lateinit var subjectRepository: SubjectRepository
    @Autowired private lateinit var documentRepository: DocumentRepository
    @Autowired private lateinit var quizAttemptAnswerRepository: QuizAttemptAnswerRepository
    @Autowired private lateinit var quizAttemptRepository: QuizAttemptRepository
    @Autowired private lateinit var quizQuestionRepository: QuizQuestionRepository
    @Autowired private lateinit var quizRepository: QuizRepository
    @Autowired private lateinit var flashcardReviewLogRepository: FlashcardReviewLogRepository
    @Autowired private lateinit var flashcardRepository: FlashcardRepository
    @Autowired private lateinit var flashcardDeckRepository: FlashcardDeckRepository

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        dailyStudyStatRepository.deleteAll()
        flashcardReviewLogRepository.deleteAll()
        flashcardRepository.deleteAll()
        flashcardDeckRepository.deleteAll()
        quizAttemptAnswerRepository.deleteAll()
        quizAttemptRepository.deleteAll()
        quizQuestionRepository.deleteAll()
        quizRepository.deleteAll()
        documentRepository.deleteAll()
        subjectRepository.deleteAll()
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
    }

    @Test
    fun `streak calculation handles active today, active yesterday grace window, gaps, and longest streak`() {
        val today = LocalDate.of(2026, 12, 13)
        // Studied 3 days in a row ending today, plus an older 4-day streak
        val dates = setOf(
            today.minusDays(10), today.minusDays(9), today.minusDays(8), today.minusDays(7),
            today.minusDays(2), today.minusDays(1), today
        )
        assertEquals(3 to 4, studyAnalyticsService.calculateStreaks(dates, today))

        // Studied yesterday and day before, not yet today -> streak still alive at 2
        val yesterdayOnly = setOf(today.minusDays(2), today.minusDays(1))
        assertEquals(2 to 2, studyAnalyticsService.calculateStreaks(yesterdayOnly, today))

        // Missed both yesterday and today -> current streak 0, longest preserved
        val broken = setOf(today.minusDays(4), today.minusDays(3))
        assertEquals(0 to 2, studyAnalyticsService.calculateStreaks(broken, today))
    }

    @Test
    fun `subject supports examDate, daysUntilExam, targetWeeklyMinutes, and explicit clearExamDate`() {
        val (_, aliceToken) = registerAndLogin("alice-exam@studymind.dev")
        val examDate = LocalDate.now(StudyAnalyticsService.DEFAULT_ZONE).plusDays(14)

        val createRes = mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "name" to "Hệ điều hành",
                            "description" to "Ôn thi cuối kỳ",
                            "examDate" to examDate.toString(),
                            "targetWeeklyMinutes" to 240
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.examDate").value(examDate.toString()))
            .andExpect(jsonPath("$.data.daysUntilExam").value(14))
            .andExpect(jsonPath("$.data.targetWeeklyMinutes").value(240))
            .andReturn()
        val subjectId = objectMapper.readTree(createRes.response.contentAsString).path("data").path("id").asString()

        // Updating name without examDate preserves examDate
        mockMvc.perform(
            patch("/api/v1/subjects/$subjectId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Hệ điều hành (HK1)"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.examDate").value(examDate.toString()))

        // Explicit clearExamDate removes examDate
        mockMvc.perform(
            patch("/api/v1/subjects/$subjectId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"clearExamDate":true,"targetWeeklyMinutes":120}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.examDate").doesNotExist())
            .andExpect(jsonPath("$.data.targetWeeklyMinutes").value(120))
    }

    @Test
    fun `study dashboard aggregates automatic streak, 7-day chart, continue reading, upcoming exams, and subject progress`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-dash@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-dash@studymind.dev")
        val today = LocalDate.now(StudyAnalyticsService.DEFAULT_ZONE)

        // Seed yesterday's study stat so today's automatic activity extends streak to 2 days
        dailyStudyStatRepository.saveAndFlush(
            DailyStudyStat(
                user = userRepository.getReferenceById(aliceId),
                studyDate = today.minusDays(1),
                totalSeconds = 600,
                flashcardsReviewed = 5
            )
        )

        // Create subject with upcoming exam in 10 days
        val examDate = today.plusDays(10)
        val subRes = mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "name" to "Mạng máy tính",
                            "examDate" to examDate.toString(),
                            "targetWeeklyMinutes" to 200
                        )
                    )
                )
        ).andExpect(status().isCreated).andReturn()
        val subjectId = UUID.fromString(objectMapper.readTree(subRes.response.contentAsString).path("data").path("id").asString())
        val subjectRef = subjectRepository.getReferenceById(subjectId)

        // Create document and update reading progress -> automatically logs reading activity & populates continueReading
        val doc = documentRepository.saveAndFlush(
            Document(
                user = userRepository.getReferenceById(aliceId),
                subject = subjectRef,
                title = "Chương 3 Tầng Giao vận",
                fileName = "chuong3.pdf",
                filePath = "test/${UUID.randomUUID()}.pdf",
                fileSize = 2048L,
                status = DocumentStatus.READY,
                totalPages = 20,
                totalChunks = 8,
                processingVersion = 1,
                processedAt = Instant.now()
            )
        )
        mockMvc.perform(
            patch("/api/v1/documents/${doc.id}/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":10}""")
        ).andExpect(status().isOk)

        // Create quiz & submit attempt (1/2 correct = 50%, 1 wrong question) -> automatically logs quiz completion
        val quiz = quizRepository.saveAndFlush(
            Quiz(
                user = userRepository.getReferenceById(aliceId),
                subject = subjectRef,
                document = doc,
                title = "Quiz TCP/UDP",
                difficulty = QuizDifficulty.MEDIUM,
                questionCount = 2,
                modelName = "mock"
            )
        )
        val q1 = quizQuestionRepository.saveAndFlush(
            QuizQuestion(quiz = quiz, questionOrder = 1, questionType = QuizQuestionType.MCQ, questionText = "Q1", optionsJson = """["A","B"]""", correctOptionIndex = 0, explanation = "Exp")
        )
        val q2 = quizQuestionRepository.saveAndFlush(
            QuizQuestion(quiz = quiz, questionOrder = 2, questionType = QuizQuestionType.MCQ, questionText = "Q2", optionsJson = """["A","B"]""", correctOptionIndex = 0, explanation = "Exp")
        )
        val startAtt = mockMvc.perform(
            post("/api/v1/quizzes/${quiz.id}/attempts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isCreated).andReturn()
        val attemptId = objectMapper.readTree(startAtt.response.contentAsString).path("data").path("id").asString()

        mockMvc.perform(
            post("/api/v1/quizzes/attempts/$attemptId/submit")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "durationSeconds" to 120,
                            "answers" to listOf(
                                mapOf("questionId" to q1.id.toString(), "selectedOptionIndex" to 0),
                                mapOf("questionId" to q2.id.toString(), "selectedOptionIndex" to 1)
                            )
                        )
                    )
                )
        ).andExpect(status().isOk)

        // Create deck with 2 cards & review 1 card -> automatically logs flashcard review
        val deck = flashcardDeckRepository.saveAndFlush(
            FlashcardDeck(user = userRepository.getReferenceById(aliceId), subject = subjectRef, document = doc, title = "Thẻ Mạng")
        )
        val card1 = flashcardRepository.saveAndFlush(
            Flashcard(deck = deck, frontText = "TCP?", backText = "Hướng kết nối", nextReviewAt = Instant.now().minusSeconds(60))
        )
        flashcardRepository.saveAndFlush(
            Flashcard(deck = deck, frontText = "UDP?", backText = "Phi kết nối", nextReviewAt = Instant.now().minusSeconds(60))
        )
        mockMvc.perform(
            post("/api/v1/flashcards/cards/${card1.id}/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"GOOD"}""")
        ).andExpect(status().isOk)

        // Fetch Alice's study dashboard
        mockMvc.perform(
            get("/api/v1/study/dashboard")
                .param("zoneId", "Asia/Ho_Chi_Minh")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.streakDays").value(2))
            .andExpect(jsonPath("$.data.longestStreakDays").value(2))
            .andExpect(jsonPath("$.data.todayFlashcardsReviewed").value(1))
            .andExpect(jsonPath("$.data.todayQuizzesCompleted").value(1))
            .andExpect(jsonPath("$.data.dueFlashcardsCount").value(1))
            .andExpect(jsonPath("$.data.wrongQuestionsCount").value(1))
            .andExpect(jsonPath("$.data.weeklyTargetMinutes").value(200))
            .andExpect(jsonPath("$.data.last7Days.length()").value(7))
            .andExpect(jsonPath("$.data.continueReading.length()").value(1))
            .andExpect(jsonPath("$.data.continueReading[0].readingProgressPercent").value(50))
            .andExpect(jsonPath("$.data.upcomingExams.length()").value(1))
            .andExpect(jsonPath("$.data.upcomingExams[0].daysUntilExam").value(10))
            .andExpect(jsonPath("$.data.subjectProgress.length()").value(1))
            .andExpect(jsonPath("$.data.subjectProgress[0].avgQuizScore").value(50.0))
            .andExpect(jsonPath("$.data.subjectProgress[0].totalCards").value(2))

        // Bob's dashboard must be completely isolated (zeros & empty lists)
        mockMvc.perform(
            get("/api/v1/study/dashboard")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.streakDays").value(0))
            .andExpect(jsonPath("$.data.continueReading.length()").value(0))
            .andExpect(jsonPath("$.data.upcomingExams.length()").value(0))
            .andExpect(jsonPath("$.data.subjectProgress.length()").value(0))
    }

    private fun registerAndLogin(email: String): Pair<UUID, String> {
        val registerRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("email" to email, "password" to "StrongPass@123", "fullName" to "Group 3 Tester")
                    )
                )
        ).andExpect(status().isCreated).andReturn()
        val userId = UUID.fromString(
            objectMapper.readTree(registerRes.response.contentAsString).path("data").path("id").asString()
        )
        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to "StrongPass@123")))
        ).andExpect(status().isOk).andReturn()
        val token = objectMapper.readTree(loginRes.response.contentAsString).path("data").path("accessToken").asString()
        return userId to token
    }
}
