package com.studymind.backend.activelearning

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.config.OpenRouterProperties
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
import com.studymind.backend.flashcard.repository.FlashcardDeckRepository
import com.studymind.backend.flashcard.repository.FlashcardRepository
import com.studymind.backend.flashcard.repository.FlashcardReviewLogRepository
import com.studymind.backend.note.repository.DocumentBookmarkRepository
import com.studymind.backend.note.repository.StudyNoteRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.quiz.repository.QuizAttemptAnswerRepository
import com.studymind.backend.quiz.repository.QuizAttemptRepository
import com.studymind.backend.quiz.repository.QuizQuestionRepository
import com.studymind.backend.quiz.repository.QuizRepository
import com.studymind.backend.user.repository.UserRepository
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/**
 * Full real end-to-end test for Group 1 (Active Learning) exercising:
 * - Real 3-page Vietnamese PDF upload & Apache PDFBox extraction
 * - Real Ollama `bge-m3` 1024-dim embedding
 * - Real Qdrant (`embedding_test` isolated collection) upsert, vector search, ordered scroll, and delete cleanup
 * - Real OpenRouter LLM for:
 *   1. RAG Chat in SOCRATIC StudyMode + switching to EXAM_DRILL
 *   2. AI Quiz generation from Qdrant chunks + attempt grading + wrong-question bank
 *   3. AI Flashcards generation from Qdrant chunks + from-message creation + SM-2 review
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(TestDatabaseConnectionGuardConfig::class)
@TestPropertySource(
    properties = [
        "spring.config.import=optional:file:.env[.properties],optional:file:./backend/.env[.properties]",
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVm",
        "app.security.jwt.issuer=studymind",
        "app.security.jwt.audience=studymind-api",
        "app.security.jwt.access-token-expiration=15m",
        "app.security.jwt.refresh-token-expiration=7d",
        "app.security.cors.allowed-origins=http://localhost:3000",
        "spring.ai.model.embedding=ollama",
        "spring.ai.vectorstore.qdrant.collection-name=embedding_test",
        "spring.ai.vectorstore.qdrant.content-field-name=doc_content",
        "app.document.processing.auto-process-on-upload=true",
        "app.document.processing.recovery-enabled=false"
    ]
)
class ActiveLearningRealE2ETest {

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
    @Autowired private lateinit var openRouterProperties: OpenRouterProperties
    @Autowired private lateinit var vectorStoreService: VectorStoreService
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var refreshTokenRepository: RefreshTokenRepository
    @Autowired private lateinit var documentRepository: DocumentRepository
    @Autowired private lateinit var documentSummaryRepository: DocumentSummaryRepository
    @Autowired private lateinit var documentBookmarkRepository: DocumentBookmarkRepository
    @Autowired private lateinit var studyNoteRepository: StudyNoteRepository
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

    private var createdDocId: UUID? = null
    private var createdUserId: UUID? = null

    @AfterEach
    fun cleanup() {
        val docId = createdDocId
        val userId = createdUserId
        if (docId != null && userId != null) {
            runCatching { vectorStoreService.deleteDocumentVectors(docId, userId) }
        }
        flashcardReviewLogRepository.deleteAll()
        flashcardRepository.deleteAll()
        flashcardDeckRepository.deleteAll()
        studyNoteRepository.deleteAll()
        documentBookmarkRepository.deleteAll()
        documentSummaryRepository.deleteAll()
        quizAttemptAnswerRepository.deleteAll()
        quizAttemptRepository.deleteAll()
        quizQuestionRepository.deleteAll()
        quizRepository.deleteAll()
        messageSourceRepository.deleteAll()
        chatMessageRepository.deleteAll()
        chatSessionDocumentRepository.deleteAll()
        chatSessionRepository.deleteAll()
        documentRepository.deleteAll()
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
        if (Files.exists(tempUploadDir)) {
            Files.walk(tempUploadDir)
                .sorted(Comparator.reverseOrder())
                .filter { it != tempUploadDir }
                .forEach { Files.deleteIfExists(it) }
        }
    }

    private fun createRealAcademicPdf(): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            val arialFile = File("C:\\Windows\\Fonts\\arial.ttf")
            val font = if (arialFile.exists()) {
                PDType0Font.load(doc, arialFile)
            } else {
                PDType1Font(Standard14Fonts.FontName.HELVETICA)
            }

            val pages = listOf(
                listOf(
                    "CHƯƠNG 1: TẮC NGHẼN (DEADLOCK) TRONG HỆ ĐIỀU HÀNH",
                    "Deadlock là trạng thái hai hay nhiều tiến trình chờ đợi lẫn nhau giải phóng tài nguyên vô hạn định.",
                    "Theo Coffman (1971), Deadlock chỉ xảy ra khi đồng thời thỏa mãn 4 điều kiện cần và đủ:",
                    "1. Loại trừ tương hỗ (Mutual Exclusion): ít nhất một tài nguyên ở chế độ không chia sẻ.",
                    "2. Giữ và chờ (Hold and Wait): tiến trình đang giữ ít nhất một tài nguyên và chờ thêm tài nguyên khác.",
                    "3. Không trưng dụng (No Preemption): tài nguyên chỉ được giải phóng tự nguyện bởi tiến trình đang giữ.",
                    "4. Chờ đợi vòng tròn (Circular Wait): tồn tại chu trình các tiến trình chờ tài nguyên của nhau."
                ),
                listOf(
                    "CHƯƠNG 2: PHÒNG TRÁNH DEADLOCK VÀ THUẬT TOÁN BANKER",
                    "Có ba chiến lược xử lý Deadlock: Ngăn ngừa (Prevention), Tránh né (Avoidance), Phát hiện và phục hồi.",
                    "Thuật toán Banker do Edsger Dijkstra đề xuất dùng để tránh Deadlock trong hệ thống nhiều thực thể tài nguyên.",
                    "Trước khi cấp phát tài nguyên, hệ điều hành kiểm tra xem trạng thái mới có phải trạng thái an toàn (Safe State) không.",
                    "Trạng thái an toàn đảm bảo tồn tại ít nhất một chuỗi thứ tự thực thi giúp mọi tiến trình hoàn thành mà không bị tắc nghẽn.",
                    "Nếu yêu cầu tài nguyên dẫn tới trạng thái không an toàn (Unsafe State), tiến trình phải chờ dù tài nguyên tạm thời còn trống."
                ),
                listOf(
                    "CHƯƠNG 3: QUẢN LÝ BỘ NHỚ PHÂN TRANG (PAGING) VÀ TLB",
                    "Phân trang (Paging) chia bộ nhớ vật lý thành các khung trang (frame) và không gian địa chỉ logic thành các trang (page).",
                    "Cơ chế phân trang loại bỏ hoàn toàn hiện tượng phân mảnh ngoài (External Fragmentation), chỉ có thể gặp phân mảnh trong ở trang cuối.",
                    "Bảng trang (Page Table) ánh xạ số hiệu trang logic sang số hiệu khung trang vật lý.",
                    "Để tăng tốc độ truy cập bộ nhớ, CPU dùng bộ nhớ đệm TLB (Translation Lookaside Buffer) lưu các ánh xạ gần đây.",
                    "Khi địa chỉ có sẵn trong TLB gọi là TLB Hit; ngược lại là TLB Miss và phải tra cứu Page Table trong RAM."
                )
            )

            for (lines in pages) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    stream.beginText()
                    stream.setFont(font, 11f)
                    stream.setLeading(16f)
                    stream.newLineAtOffset(40f, 740f)
                    for (line in lines) {
                        stream.showText(line)
                        stream.newLine()
                    }
                    stream.endText()
                }
            }
            doc.save(out)
        }
        return out.toByteArray()
    }

    @Test
    fun `real E2E with 3-page Vietnamese PDF, Ollama BGE-M3, Qdrant, and OpenRouter LLM for StudyMode, Quiz, and Flashcards`() {
        assumeTrue(
            openRouterProperties.apiKey.isNotBlank() && openRouterProperties.model.isNotBlank(),
            "Skipping real LLM E2E because OPENROUTER_API_KEY / OPENROUTER_MODEL is not configured"
        )

        // 1. Register & login
        val regRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("fullName" to "Real E2E Student", "email" to "e2e-group1@studymind.dev", "password" to "StrongPass@123")
                    )
                )
        ).andExpect(status().isCreated).andReturn()
        val userId = UUID.fromString(objectMapper.readTree(regRes.response.contentAsString).path("data").path("id").asString())
        createdUserId = userId

        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "e2e-group1@studymind.dev", "password" to "StrongPass@123")))
        ).andExpect(status().isOk).andReturn()
        val token = objectMapper.readTree(loginRes.response.contentAsString).path("data").path("accessToken").asString()

        // 2. Upload real 3-page Vietnamese PDF -> wait until READY in PostgreSQL & indexed in Qdrant
        val uploadRes = mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "he-dieu-hanh-e2e.pdf", "application/pdf", createRealAcademicPdf()))
                .param("title", "Giáo trình Hệ điều hành (E2E)")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isCreated)
            .andReturn()

        val docId = UUID.fromString(objectMapper.readTree(uploadRes.response.contentAsString).path("data").path("id").asString())
        createdDocId = docId

        var statusStr = "UPLOADED"
        val deadline = System.currentTimeMillis() + 60_000L
        while (System.currentTimeMillis() < deadline && statusStr != "READY" && statusStr != "FAILED") {
            val statusRes = mockMvc.perform(
                get("/api/v1/documents/$docId/status")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            ).andExpect(status().isOk).andReturn()
            statusStr = objectMapper.readTree(statusRes.response.contentAsString).path("data").path("status").asString()
            if (statusStr == "READY" || statusStr == "FAILED") break
            Thread.sleep(400)
        }
        assertEquals("READY", statusStr, "Document must become READY after real PDFBox + Ollama + Qdrant pipeline")

        val qdrantCount = vectorStoreService.countDocumentVectors(docId, userId, 1)
        assertTrue(qdrantCount >= 3L, "Expected >= 3 indexed chunks in Qdrant embedding_test, got $qdrantCount")
        println("[E2E] Real PDF indexed in Qdrant: $qdrantCount vectors (3 pages)")

        // 3. Real RAG Chat across ALL 4 StudyModes: QA -> SOCRATIC -> FEYNMAN -> EXAM_DRILL (3 turns)
        val convRes = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentIds" to listOf(docId.toString()),
                            "title" to "Ôn Deadlock & Paging",
                            "studyMode" to "QA"
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.studyMode").value("QA"))
            .andReturn()
        val convId = objectMapper.readTree(convRes.response.contentAsString).path("data").path("id").asString()

        // 3a. QA Mode
        val qaRes = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Cơ chế phân trang (Paging) loại bỏ phân mảnh nào và TLB dùng để làm gì?")))
        ).andExpect(status().isCreated).andReturn()
        val qaMsgNode = objectMapper.readTree(qaRes.response.contentAsString).path("data")
        val qaAnswer = qaMsgNode.path("content").asString()
        val qaSources = qaMsgNode.path("sources").size()
        assertTrue(qaAnswer.length > 30, "Expected substantive QA answer")
        assertTrue(qaSources >= 1, "Expected >= 1 verified Qdrant citation in QA mode")
        println("[E2E] QA mode ($qaSources citations): ${qaAnswer.take(220).replace("\n", " ")}...")

        // 3b. SOCRATIC Mode
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"studyMode":"SOCRATIC"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.studyMode").value("SOCRATIC"))

        val chatRes = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Thuật toán Banker dùng để làm gì và trạng thái an toàn là gì?")))
        )
            .andExpect(status().isCreated)
            .andReturn()
        val chatMsgNode = objectMapper.readTree(chatRes.response.contentAsString).path("data")
        val assistantMsgId = chatMsgNode.path("id").asString()
        val answerText = chatMsgNode.path("content").asString()
        val sourcesCount = chatMsgNode.path("sources").size()
        assertTrue(answerText.length > 30, "Expected substantive Socratic answer from OpenRouter")
        assertTrue(sourcesCount >= 1, "Expected >= 1 verified Qdrant citation source")
        assertTrue(answerText.contains("?"), "Expected SOCRATIC mode to include a guiding question")
        println("[E2E] SOCRATIC mode ($sourcesCount citations): ${answerText.take(220).replace("\n", " ")}...")

        // 3c. FEYNMAN Mode
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"studyMode":"FEYNMAN"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.studyMode").value("FEYNMAN"))

        val feynmanRes = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Giải thích đơn giản về TLB Hit và TLB Miss")))
        ).andExpect(status().isCreated).andReturn()
        val feynmanNode = objectMapper.readTree(feynmanRes.response.contentAsString).path("data")
        val feynmanAnswer = feynmanNode.path("content").asString()
        assertTrue(feynmanAnswer.length > 40, "Expected substantive Feynman explanation")
        assertTrue(feynmanNode.path("sources").size() >= 1, "Expected >= 1 citation in FEYNMAN mode")
        println("[E2E] FEYNMAN mode: ${feynmanAnswer.take(240).replace("\n", " ")}...")

        // 3d. EXAM_DRILL Mode: Turn 1 (Ask) -> Turn 2 (Grade student answer) -> Turn 3 (Skip/Switch question)
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"studyMode":"EXAM_DRILL"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.studyMode").value("EXAM_DRILL"))

        val examTurn1 = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Hãy hỏi tôi 1 câu vấn đáp về 4 điều kiện Coffman gây ra Deadlock")))
        ).andExpect(status().isCreated).andReturn()
        val examQText = objectMapper.readTree(examTurn1.response.contentAsString).path("data").path("content").asString()
        println("[E2E] EXAM_DRILL Turn 1 (Question): ${examQText.take(220).replace("\n", " ")}...")

        val examTurn2 = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Theo em gồm có Mutual Exclusion và Hold and Wait, còn 2 điều kiện kia em chưa nhớ rõ.")))
        ).andExpect(status().isCreated).andReturn()
        val examGradeText = objectMapper.readTree(examTurn2.response.contentAsString).path("data").path("content").asString()
        println("[E2E] EXAM_DRILL Turn 2 (Grading): ${examGradeText.take(360).replace("\n", " ")}...")
        assertTrue(
            examGradeText.contains("Đánh giá", ignoreCase = true) || examGradeText.contains("Nhận xét", ignoreCase = true),
            "Expected EXAM_DRILL Turn 2 to grade/comment on student answer, got: $examGradeText"
        )

        val examTurn3 = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Đổi câu khác về phân trang Paging")))
        ).andExpect(status().isCreated).andReturn()
        val examSwitchText = objectMapper.readTree(examTurn3.response.contentAsString).path("data").path("content").asString()
        println("[E2E] EXAM_DRILL Turn 3 (Switch Question): ${examSwitchText.take(240).replace("\n", " ")}...")
        assertTrue(
            examSwitchText.contains("Câu hỏi", ignoreCase = true) || examSwitchText.contains("?"),
            "Expected EXAM_DRILL Turn 3 to ask a new question, got: $examSwitchText"
        )

        // 4. Real AI Quiz generation from Qdrant chunks (pages 1..3)
        val quizGenRes = mockMvc.perform(
            post("/api/v1/quizzes/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentId" to docId.toString(),
                            "questionCount" to 4,
                            "difficulty" to "MEDIUM",
                            "pageFrom" to 1,
                            "pageTo" to 3
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andReturn()
        val quizNode = objectMapper.readTree(quizGenRes.response.contentAsString).path("data")
        val quizId = quizNode.path("id").asString()
        val questionsNode = quizNode.path("questions")
        assertTrue(questionsNode.size() in 1..4, "Expected generated quiz questions")
        val firstQuestion = questionsNode.get(0)
        val firstQuestionId = firstQuestion.path("id").asString()
        val firstPage = firstQuestion.path("sourcePageNumber").asInt()
        assertTrue(firstPage in 1..3, "Source page must be verified in 1..3, got $firstPage")
        println("[E2E] Real AI Quiz generated: '${quizNode.path("title").asString()}' (${questionsNode.size()} questions, Q1 page=$firstPage: ${firstQuestion.path("questionText").asString()})")

        // Instant check on real AI-generated question
        mockMvc.perform(
            post("/api/v1/quizzes/$quizId/questions/$firstQuestionId/check")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"selectedOptionIndex":0}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.questionId").value(firstQuestionId))
            .andExpect(jsonPath("$.data.correctOptionIndex").isNumber)
            .andExpect(jsonPath("$.data.explanation").isNotEmpty)

        // Start & submit attempt (pick option 0 for all questions)
        val startAttRes = mockMvc.perform(
            post("/api/v1/quizzes/$quizId/attempts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isCreated).andReturn()
        val attemptId = objectMapper.readTree(startAttRes.response.contentAsString).path("data").path("id").asString()

        val answersPayload = (0 until questionsNode.size()).map { i ->
            mapOf("questionId" to questionsNode.get(i).path("id").asString(), "selectedOptionIndex" to 0)
        }
        val submitRes = mockMvc.perform(
            post("/api/v1/quizzes/attempts/$attemptId/submit")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("durationSeconds" to 25, "answers" to answersPayload)))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andReturn()
        val score = objectMapper.readTree(submitRes.response.contentAsString).path("data").path("score").asDouble()
        println("[E2E] Quiz attempt graded: score=$score%")

        // 5. Real AI Flashcard Deck generation from Qdrant chunks
        val deckGenRes = mockMvc.perform(
            post("/api/v1/flashcards/decks/generate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentId" to docId.toString(),
                            "cardCount" to 4,
                            "pageFrom" to 1,
                            "pageTo" to 3
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andReturn()
        val deckNode = objectMapper.readTree(deckGenRes.response.contentAsString).path("data")
        val deckCards = deckNode.path("cards")
        assertTrue(deckCards.size() >= 1, "Expected >= 1 generated flashcard from real Qdrant chunks")
        val firstCard = deckCards.get(0)
        val firstCardId = firstCard.path("id").asString()
        assertTrue(firstCard.path("sourcePageNumber").asInt() in 1..3)
        println("[E2E] Real AI Flashcard Deck: '${deckNode.path("title").asString()}' (${deckCards.size()} cards, C1 front='${firstCard.path("frontText").asString()}')")

        // 6. Real Flashcard creation from the RAG Chat assistant message
        val fromMsgRes = mockMvc.perform(
            post("/api/v1/flashcards/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to assistantMsgId, "maxCards" to 2)))
        )
            .andExpect(status().isOk)
            .andReturn()
        val fromMsgCards = objectMapper.readTree(fromMsgRes.response.contentAsString).path("data").path("createdCards")
        assertTrue(fromMsgCards.size() >= 1, "Expected >= 1 flashcard created from real RAG chat answer")
        println("[E2E] Created ${fromMsgCards.size()} flashcard(s) directly from real RAG Chat message!")

        // 7. SM-2 Review on real card
        mockMvc.perform(
            post("/api/v1/flashcards/cards/$firstCardId/review")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"rating":"EASY"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.intervalDays").value(4))
            .andExpect(jsonPath("$.data.isDue").value(false))

        // 7b. Group 2 Real E2E: Reading progress, Bookmark, Note from RAG message, and GLOSSARY + STUDY_GUIDE summaries
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":2}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.readingProgressPercent").value(67))

        mockMvc.perform(
            post("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"pageNumber":2,"label":"Thuật toán Banker"}""")
        ).andExpect(status().isCreated)

        mockMvc.perform(
            get("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].label").value("Thuật toán Banker"))

        mockMvc.perform(
            post("/api/v1/notes/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to assistantMsgId, "colorTag" to "BLUE")))
        ).andExpect(status().isCreated)

        mockMvc.perform(
            get("/api/v1/notes")
                .param("documentId", docId.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(1))

        val glossaryRes = mockMvc.perform(
            post("/api/v1/documents/$docId/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"summaryType":"GLOSSARY"}""")
        ).andExpect(status().isCreated).andReturn()
        val glossaryText = objectMapper.readTree(glossaryRes.response.contentAsString).path("data").path("content").asString()
        assertTrue(glossaryText.length > 50, "Expected substantive GLOSSARY from OpenRouter")
        println("[E2E] Real GLOSSARY summary: ${glossaryText.take(220).replace("\n", " ")}...")

        val studyGuideRes = mockMvc.perform(
            post("/api/v1/documents/$docId/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"summaryType":"STUDY_GUIDE"}""")
        ).andExpect(status().isCreated).andReturn()
        val studyGuideText = objectMapper.readTree(studyGuideRes.response.contentAsString).path("data").path("content").asString()
        assertTrue(studyGuideText.length > 80, "Expected substantive STUDY_GUIDE from OpenRouter")
        println("[E2E] Real STUDY_GUIDE summary: ${studyGuideText.take(220).replace("\n", " ")}...")

        // 8. Delete document and verify Qdrant vectors cleaned up to 0
        mockMvc.perform(
            delete("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isNoContent)

        assertEquals(0L, vectorStoreService.countDocumentVectors(docId, userId, null))
        createdDocId = null
        println("[E2E] Document deleted and Qdrant vectors verified 0!")
    }
}
