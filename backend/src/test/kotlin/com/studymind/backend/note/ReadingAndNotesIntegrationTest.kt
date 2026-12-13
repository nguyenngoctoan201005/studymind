package com.studymind.backend.note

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
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
import com.studymind.backend.document.service.DocumentSummaryService
import com.studymind.backend.note.repository.DocumentBookmarkRepository
import com.studymind.backend.note.repository.StudyNoteRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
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
    ReadingAndNotesIntegrationTest.FakeAiBeansConfig::class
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
class ReadingAndNotesIntegrationTest {

    class FakeLlmService : LlmService {
        var nextResult: LlmResult = LlmResult("## Mock summary", "fake-llm")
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
    @Autowired private lateinit var subjectRepository: SubjectRepository
    @Autowired private lateinit var documentRepository: DocumentRepository
    @Autowired private lateinit var documentSummaryRepository: DocumentSummaryRepository
    @Autowired private lateinit var documentSummaryService: DocumentSummaryService
    @Autowired private lateinit var documentBookmarkRepository: DocumentBookmarkRepository
    @Autowired private lateinit var studyNoteRepository: StudyNoteRepository
    @Autowired private lateinit var chatSessionRepository: ChatSessionRepository
    @Autowired private lateinit var chatSessionDocumentRepository: ChatSessionDocumentRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var messageSourceRepository: MessageSourceRepository
    @Autowired private lateinit var fakeLlmService: FakeLlmService
    @Autowired private lateinit var fakeVectorStoreService: FakeVectorStoreService

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        fakeVectorStoreService.chunksByDoc.clear()
        studyNoteRepository.deleteAll()
        documentBookmarkRepository.deleteAll()
        messageSourceRepository.deleteAll()
        chatMessageRepository.deleteAll()
        chatSessionDocumentRepository.deleteAll()
        chatSessionRepository.deleteAll()
        documentSummaryRepository.deleteAll()
        documentRepository.deleteAll()
        subjectRepository.deleteAll()
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
    }

    @Test
    fun `reading progress tracks lastReadPage, monotonic maxReadPage, percentage, validation, and ownership`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-progress@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-progress@studymind.dev")
        val doc = createDocument(aliceId, "Giáo trình Giải tích", totalPages = 20)
        val docId = doc.id!!

        // Update to page 10 -> 50%
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":10}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.lastReadPage").value(10))
            .andExpect(jsonPath("$.data.maxReadPage").value(10))
            .andExpect(jsonPath("$.data.readingProgressPercent").value(50))
            .andExpect(jsonPath("$.data.lastOpenedAt").isNotEmpty)

        // Scroll back to page 4 -> lastReadPage=4, maxReadPage stays 10 (50%)
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":4}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.lastReadPage").value(4))
            .andExpect(jsonPath("$.data.maxReadPage").value(10))
            .andExpect(jsonPath("$.data.readingProgressPercent").value(50))

        // Reach final page 20 -> 100%, reflected in GET /documents/{id} and GET /documents list
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":20}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.readingProgressPercent").value(100))

        mockMvc.perform(
            get("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.lastReadPage").value(20))
            .andExpect(jsonPath("$.data.maxReadPage").value(20))
            .andExpect(jsonPath("$.data.readingProgressPercent").value(100))

        mockMvc.perform(
            get("/api/v1/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content[0].readingProgressPercent").value(100))

        // Exceeds totalPages -> 400 validation error
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":25}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Page 0 -> 400 validation error
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":0}""")
        )
            .andExpect(status().isBadRequest)

        // Bob cannot update Alice's document reading progress
        mockMvc.perform(
            patch("/api/v1/documents/$docId/reading-progress")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"lastReadPage":5}""")
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `document bookmarks support upsert, ordering, delete by id or page, and ownership isolation`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-bm@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-bm@studymind.dev")
        val doc = createDocument(aliceId, "Hệ điều hành", totalPages = 50)
        val docId = doc.id!!

        // Create bookmark at page 12
        val create1 = mockMvc.perform(
            post("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"pageNumber":12,"label":"Thuật toán Banker"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.pageNumber").value(12))
            .andExpect(jsonPath("$.data.label").value("Thuật toán Banker"))
            .andReturn()
        val bm12Id = objectMapper.readTree(create1.response.contentAsString).path("data").path("id").asString()

        // Create bookmark at page 3
        mockMvc.perform(
            post("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"pageNumber":3,"label":"4 điều kiện Coffman"}""")
        ).andExpect(status().isCreated)

        // Upsert same page 12 updates label -> 200 OK
        mockMvc.perform(
            post("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"pageNumber":12,"label":"Banker & Safe State"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.id").value(bm12Id))
            .andExpect(jsonPath("$.data.label").value("Banker & Safe State"))

        // List ordered by pageNumber ASC -> [3, 12]
        mockMvc.perform(
            get("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].pageNumber").value(3))
            .andExpect(jsonPath("$.data[1].pageNumber").value(12))

        // Bob cannot list or delete Alice's bookmarks
        mockMvc.perform(
            get("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        // Delete page 3 by pageNumber, delete page 12 by bookmarkId
        mockMvc.perform(
            delete("/api/v1/documents/$docId/bookmarks/page/3")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            delete("/api/v1/documents/$docId/bookmarks/$bm12Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            get("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(0))

        // Validation: page > totalPages -> 400; deleting missing bookmark -> 404 NOTE_404_BOOKMARK
        mockMvc.perform(
            post("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"pageNumber":99,"label":"Ngoài phạm vi"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        mockMvc.perform(
            delete("/api/v1/documents/$docId/bookmarks/page/12")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("NOTE_404_BOOKMARK"))
    }

    @Test
    fun `study notes full CRUD, search, pinning, chat from-message saving, and ownership isolation`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-note@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-note@studymind.dev")
        val subject = createSubject(aliceId, "Mạng máy tính")
        val doc = createDocument(aliceId, "Tầng Giao vận", totalPages = 40, subject = subject)
        val docId = doc.id!!

        // Create manual note linked to doc -> inherits subject automatically
        val noteRes = mockMvc.perform(
            post("/api/v1/notes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentId" to docId.toString(),
                            "pageNumber" to 15,
                            "title" to "Cơ chế kiểm soát tắc nghẽn TCP",
                            "content" to "Slow Start tăng cwnd theo hàm mũ đến khi đạt ssthresh.",
                            "colorTag" to "AMBER",
                            "isPinned" to false
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.subjectId").value(subject.id.toString()))
            .andExpect(jsonPath("$.data.subjectName").value("Mạng máy tính"))
            .andExpect(jsonPath("$.data.pageNumber").value(15))
            .andExpect(jsonPath("$.data.colorTag").value("AMBER"))
            .andReturn()
        val note1Id = objectMapper.readTree(noteRes.response.contentAsString).path("data").path("id").asString()

        // Create note directly from RAG Chat ASSISTANT message
        val session = chatSessionRepository.saveAndFlush(
            ChatSession(user = userRepository.getReferenceById(aliceId), title = "Hỏi đáp TCP/UDP", studyMode = StudyMode.QA)
        )
        val userMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(session = session, role = MessageRole.USER, content = "3-way handshake hoạt động thế nào?", messageOrder = 1)
        )
        val assistantMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = "Gồm 3 bước: SYN -> SYN-ACK -> ACK để thiết lập kết nối TCP [1].",
                messageOrder = 2,
                modelName = "mock-llm"
            )
        )
        messageSourceRepository.saveAndFlush(
            MessageSource(
                message = assistantMsg,
                document = doc,
                qdrantPointId = UUID.randomUUID(),
                documentName = doc.title,
                pageNumber = 9,
                excerpt = "SYN, SYN-ACK, ACK",
                relevanceScore = 0.91,
                processingVersion = 1,
                sourceOrder = 1
            )
        )

        // Reject saving from USER message
        mockMvc.perform(
            post("/api/v1/notes/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to userMsg.id.toString())))
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Save from ASSISTANT message
        val fromMsgRes = mockMvc.perform(
            post("/api/v1/notes/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to assistantMsg.id.toString(), "colorTag" to "BLUE")))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.title").value("3-way handshake hoạt động thế nào?"))
            .andExpect(jsonPath("$.data.documentId").value(docId.toString()))
            .andExpect(jsonPath("$.data.pageNumber").value(9))
            .andExpect(jsonPath("$.data.sourceMessageId").value(assistantMsg.id.toString()))
            .andReturn()
        val note2Id = objectMapper.readTree(fromMsgRes.response.contentAsString).path("data").path("id").asString()

        // Pin note1 -> note1 should appear first when listing
        mockMvc.perform(
            patch("/api/v1/notes/$note1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"isPinned":true,"colorTag":"GREEN"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.isPinned").value(true))
            .andExpect(jsonPath("$.data.colorTag").value("GREEN"))

        mockMvc.perform(
            get("/api/v1/notes")
                .param("subjectId", subject.id.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(2))
            .andExpect(jsonPath("$.data.content[0].id").value(note1Id))

        // Full-text search `q` and colorTag filter + wildcard escaping (% should not match all)
        mockMvc.perform(
            get("/api/v1/notes")
                .param("q", "SYN-ACK")
                .param("colorTag", "BLUE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(note2Id))

        mockMvc.perform(
            get("/api/v1/notes")
                .param("q", "%")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(0))

        // Invalid colorTag filter & blank title PATCH -> 400 validation error
        mockMvc.perform(
            get("/api/v1/notes")
                .param("colorTag", "INVALID_COLOR")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        mockMvc.perform(
            patch("/api/v1/notes/$note1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Ownership isolation: Bob cannot save from Alice's message or read/delete Alice's note
        mockMvc.perform(
            post("/api/v1/notes/from-message")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("messageId" to assistantMsg.id.toString())))
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("CHAT_404_MESSAGE"))

        mockMvc.perform(
            get("/api/v1/notes/$note1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        mockMvc.perform(
            delete("/api/v1/notes/$note1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        // Delete note1 cleanly
        mockMvc.perform(
            delete("/api/v1/notes/$note1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            get("/api/v1/notes/$note1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNotFound)
    }

    @Test
    fun `document summaries support GLOSSARY and STUDY_GUIDE types in PostgreSQL`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-summary-g2@studymind.dev")
        val doc = createDocument(aliceId, "Cơ sở dữ liệu", totalPages = 15)
        val docId = doc.id!!

        fakeVectorStoreService.chunksByDoc[docId] = listOf(
            DocumentChunk(
                pointId = UUID.randomUUID(),
                chunkId = "db-1",
                documentId = docId,
                userId = aliceId,
                pageNumber = 3,
                chunkIndex = 0,
                processingVersion = 1,
                content = "ACID gồm 4 tính chất: Atomicity, Consistency, Isolation, Durability.",
                estimatedTokens = 20
            )
        )

        // GLOSSARY
        fakeLlmService.nextResult = LlmResult(
            content = "## Giao dịch\n- **ACID:** Tập 4 tính chất bảo đảm tính toàn vẹn giao dịch *(Tr. 3)*.",
            modelName = "mock-glossary-llm"
        )
        mockMvc.perform(
            post("/api/v1/documents/$docId/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"summaryType":"GLOSSARY"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.summaryType").value("GLOSSARY"))

        // STUDY_GUIDE
        fakeLlmService.nextResult = LlmResult(
            content = "## 1. Mục tiêu kiến thức cần nắm\n- Hiểu rõ 4 tính chất ACID *(Tr. 3)*.",
            modelName = "mock-study-guide-llm"
        )
        mockMvc.perform(
            post("/api/v1/documents/$docId/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"summaryType":"STUDY_GUIDE"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.summaryType").value("STUDY_GUIDE"))

        // Verify cached GET for both types
        mockMvc.perform(
            get("/api/v1/documents/$docId/summary")
                .param("summaryType", "GLOSSARY")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.summaryType").value("GLOSSARY"))

        mockMvc.perform(
            get("/api/v1/documents/$docId/summary")
                .param("summaryType", "STUDY_GUIDE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.summaryType").value("STUDY_GUIDE"))

        // Regenerate STUDY_GUIDE updates content
        fakeLlmService.nextResult = LlmResult(
            content = "## 1. Mục tiêu (bản cập nhật)\n- Bổ sung mức cô lập Isolation *(Tr. 3)*.",
            modelName = "mock-study-guide-v2"
        )
        mockMvc.perform(
            post("/api/v1/documents/$docId/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"summaryType":"STUDY_GUIDE","regenerate":true}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.modelName").value("mock-study-guide-v2"))

        // Delete ONLY GLOSSARY -> GLOSSARY returns 404 while STUDY_GUIDE remains intact
        mockMvc.perform(
            delete("/api/v1/documents/$docId/summary")
                .param("summaryType", "GLOSSARY")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            get("/api/v1/documents/$docId/summary")
                .param("summaryType", "GLOSSARY")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404_SUMMARY"))

        mockMvc.perform(
            get("/api/v1/documents/$docId/summary")
                .param("summaryType", "STUDY_GUIDE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isOk)

        // Invalid summaryType -> 400 DOC_400_SUMMARY_TYPE
        mockMvc.perform(
            get("/api/v1/documents/$docId/summary")
                .param("summaryType", "NON_EXISTENT")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("DOC_400_SUMMARY_TYPE"))
    }

    @Test
    fun `deleting document cascades bookmarks but preserves study notes with null documentId`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-cascade@studymind.dev")
        val doc = createDocument(aliceId, "Tài liệu tạm", totalPages = 10)
        val docId = doc.id!!

        mockMvc.perform(
            post("/api/v1/documents/$docId/bookmarks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"pageNumber":5,"label":"Trang quan trọng"}""")
        ).andExpect(status().isCreated)

        val noteRes = mockMvc.perform(
            post("/api/v1/notes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "documentId" to docId.toString(),
                            "pageNumber" to 5,
                            "title" to "Ghi chú không được mất khi xóa PDF",
                            "content" to "Kiến thức tự tóm tắt rất quan trọng."
                        )
                    )
                )
        ).andExpect(status().isCreated).andReturn()
        val noteId = objectMapper.readTree(noteRes.response.contentAsString).path("data").path("id").asString()

        // Delete document via API
        mockMvc.perform(
            delete("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        // Bookmarks must be cascaded (0 rows)
        assertEquals(0L, documentBookmarkRepository.count())

        // Study note must STILL exist with documentId = null!
        mockMvc.perform(
            get("/api/v1/notes/$noteId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("Ghi chú không được mất khi xóa PDF"))
            .andExpect(jsonPath("$.data.documentId").doesNotExist())
    }

    @Test
    fun `summary instructions cover all 5 SummaryType modes distinctly`() {
        assertEquals(5, SummaryType.entries.size)
        val formatPrompts = SummaryType.entries.map { documentSummaryService.formatInstructionFor(it) }
        val mapPrompts = SummaryType.entries.map { documentSummaryService.mapInstructionFor(it) }
        assertEquals(5, formatPrompts.distinct().size)
        assertEquals(5, mapPrompts.distinct().size)
        assertTrue(documentSummaryService.formatInstructionFor(SummaryType.GLOSSARY).contains("Thuật ngữ"))
        assertTrue(documentSummaryService.formatInstructionFor(SummaryType.STUDY_GUIDE).contains("Đề cương"))
        assertNotEquals(
            documentSummaryService.formatInstructionFor(SummaryType.GLOSSARY),
            documentSummaryService.formatInstructionFor(SummaryType.STUDY_GUIDE)
        )
    }

    private fun registerAndLogin(email: String): Pair<UUID, String> {
        val registerRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("email" to email, "password" to "StrongPass@123", "fullName" to "Group 2 Tester")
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

    private fun createSubject(userId: UUID, name: String): Subject =
        subjectRepository.saveAndFlush(
            Subject(
                user = userRepository.getReferenceById(userId),
                name = name,
                description = "Môn kiểm thử"
            )
        )

    private fun createDocument(
        userId: UUID,
        title: String,
        totalPages: Int,
        subject: Subject? = null
    ): Document =
        documentRepository.saveAndFlush(
            Document(
                user = userRepository.getReferenceById(userId),
                subject = subject,
                title = title,
                fileName = "${title.lowercase().replace(' ', '_')}.pdf",
                filePath = "test/${UUID.randomUUID()}.pdf",
                fileSize = 2048L,
                status = DocumentStatus.READY,
                totalPages = totalPages,
                totalChunks = 5,
                processingVersion = 1,
                processedAt = Instant.now()
            )
        )
}
