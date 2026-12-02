package com.studymind.backend.chat

import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.llm.LlmMessage
import com.studymind.backend.ai.llm.LlmMessageRole
import com.studymind.backend.ai.llm.LlmResult
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.storage.service.FileStorageService
import com.studymind.backend.user.repository.UserRepository
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(
    TestDatabaseConnectionGuardConfig::class,
    ChatAndRagIntegrationTest.FakeRagTestConfig::class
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
        "app.ai.openrouter.model=openai/gpt-4o-mini",
        "app.ai.rag.top-k=5",
        "app.ai.rag.similarity-threshold=0.35",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class ChatAndRagIntegrationTest {

    @TestConfiguration
    class FakeRagTestConfig {
        @Bean
        @Primary
        fun ragFakeEmbeddingService(): StubEmbeddingService = StubEmbeddingService()

        @Bean
        @Primary
        fun ragFakeVectorStoreService(): StubVectorStoreService = StubVectorStoreService()

        @Bean
        @Primary
        fun ragFakeLlmService(): StubLlmService = StubLlmService()
    }

    class StubEmbeddingService : EmbeddingService {
        val failWith = AtomicReference<Throwable?>(null)

        fun reset() {
            failWith.set(null)
        }

        override fun embedTexts(texts: List<String>): List<FloatArray> {
            failWith.get()?.let { throw it }
            return texts.map { FloatArray(1024) { 0.05f } }
        }
    }

    class StubVectorStoreService : VectorStoreService {
        val indexedChunks = CopyOnWriteArrayList<RetrievedChunk>()
        val failSearchWith = AtomicReference<Throwable?>(null)

        fun reset() {
            indexedChunks.clear()
            failSearchWith.set(null)
        }

        override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) {}

        override fun verifyDocumentVersionChunkCount(documentId: UUID, userId: UUID, processingVersion: Int, expectedCount: Int) {}

        override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) {
            indexedChunks.removeIf { it.documentId == documentId && it.userId == userId && it.processingVersion == processingVersion }
        }

        override fun deleteDocumentVectors(documentId: UUID, userId: UUID) {
            indexedChunks.removeIf { it.documentId == documentId && it.userId == userId }
        }

        override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long =
            indexedChunks.count {
                it.documentId == documentId &&
                    it.userId == userId &&
                    (processingVersion == null || it.processingVersion == processingVersion)
            }.toLong()

        override fun searchMultiDocumentChunks(
            queryVector: FloatArray,
            userId: UUID,
            documentScopes: List<DocumentVectorScope>,
            topK: Int,
            similarityThreshold: Double
        ): List<RetrievedChunk> {
            failSearchWith.get()?.let { throw it }
            val allowed = documentScopes.associate { it.documentId to it.processingVersion }
            return indexedChunks
                .filter {
                    it.userId == userId &&
                        allowed[it.documentId] == it.processingVersion &&
                        it.score >= similarityThreshold
                }
                .sortedByDescending { it.score }
                .take(topK)
        }

        override fun getDocumentChunksOrdered(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            maxChunks: Int
        ): List<DocumentChunk> =
            indexedChunks
                .filter { it.documentId == documentId && it.userId == userId && it.processingVersion == processingVersion }
                .sortedWith(compareBy<RetrievedChunk>({ it.pageNumber }, { it.chunkIndex }))
                .take(maxChunks)
                .map {
                    DocumentChunk(
                        pointId = it.pointId,
                        chunkId = it.chunkId,
                        documentId = it.documentId,
                        userId = it.userId,
                        pageNumber = it.pageNumber,
                        chunkIndex = it.chunkIndex,
                        processingVersion = it.processingVersion,
                        content = it.content,
                        estimatedTokens = 0
                    )
                }
    }

    class StubLlmService : LlmService {
        val callCount = AtomicInteger(0)
        val lastMessages = AtomicReference<List<LlmMessage>>(emptyList())
        val nextAnswer = AtomicReference("Câu trả lời mặc định từ tài liệu.")
        val nextModel = AtomicReference("openai/gpt-4o-mini")
        val failWith = AtomicReference<Throwable?>(null)
        val delayMs = AtomicInteger(0)

        fun reset() {
            callCount.set(0)
            lastMessages.set(emptyList())
            nextAnswer.set("Câu trả lời mặc định từ tài liệu.")
            nextModel.set("openai/gpt-4o-mini")
            failWith.set(null)
            delayMs.set(0)
        }

        override fun generate(messages: List<LlmMessage>): LlmResult {
            callCount.incrementAndGet()
            lastMessages.set(messages)
            val sleep = delayMs.get()
            if (sleep > 0) Thread.sleep(sleep.toLong())
            failWith.get()?.let { throw it }
            return LlmResult(content = nextAnswer.get(), modelName = nextModel.get())
        }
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
    @Autowired private lateinit var chatSessionRepository: ChatSessionRepository
    @Autowired private lateinit var chatSessionDocumentRepository: ChatSessionDocumentRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var messageSourceRepository: MessageSourceRepository
    @Autowired private lateinit var fileStorageService: FileStorageService
    @Autowired private lateinit var stubEmbeddingService: StubEmbeddingService
    @Autowired private lateinit var stubVectorStoreService: StubVectorStoreService
    @Autowired private lateinit var stubLlmService: StubLlmService

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        stubEmbeddingService.reset()
        stubVectorStoreService.reset()
        stubLlmService.reset()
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

    private fun registerAndLogin(email: String): Pair<UUID, String> {
        val regRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("fullName" to "RAG Student", "email" to email, "password" to "StrongPass@123")))
        ).andExpect(status().isCreated).andReturn()
        val userId = UUID.fromString(objectMapper.readTree(regRes.response.contentAsString).get("data").get("id").asString())

        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to "StrongPass@123")))
        ).andExpect(status().isOk).andReturn()
        val token = objectMapper.readTree(loginRes.response.contentAsString).get("data").get("accessToken").asString()
        return userId to token
    }

    private fun createReadyDocument(ownerId: UUID, title: String, version: Int = 1): Document {
        val pdfBytes = ByteArrayOutputStream().use { out ->
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                doc.save(out)
            }
            out.toByteArray()
        }
        val stored = fileStorageService.storePdf(ByteArrayInputStream(pdfBytes), pdfBytes.size.toLong(), ownerId.toString())
        val user = userRepository.findById(ownerId).orElseThrow()
        return documentRepository.saveAndFlush(
            Document(
                user = user,
                title = title,
                fileName = "study.pdf",
                filePath = stored.relativePath,
                fileSize = stored.fileSize,
                contentType = stored.contentType,
                status = DocumentStatus.READY,
                totalPages = 5,
                totalChunks = 4,
                processingVersion = version,
                processedAt = Instant.now()
            )
        )
    }

    private fun createConversation(token: String, documentId: UUID, title: String = "RAG Chat"): UUID {
        val res = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentId" to documentId.toString(), "title" to title)))
        ).andExpect(status().isCreated).andReturn()
        return UUID.fromString(objectMapper.readTree(res.response.contentAsString).get("data").get("id").asString())
    }

    private fun seedChunk(
        documentId: UUID,
        userId: UUID,
        version: Int,
        pageNumber: Int,
        chunkIndex: Int,
        content: String,
        score: Double
    ): RetrievedChunk {
        val chunk = RetrievedChunk(
            pointId = DocumentChunk.deterministicPointId(documentId, version, pageNumber, chunkIndex),
            chunkId = DocumentChunk.buildChunkId(documentId, version, pageNumber, chunkIndex),
            documentId = documentId,
            userId = userId,
            pageNumber = pageNumber,
            chunkIndex = chunkIndex,
            processingVersion = version,
            content = content,
            score = score
        )
        stubVectorStoreService.indexedChunks.add(chunk)
        return chunk
    }

    @Test
    fun `sendMessage should filter strictly by user, document, and version, ground citations on retrieved chunks, and update session timestamp`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-rag@studymind.dev")
        val (bobId, bobToken) = registerAndLogin("bob-rag@studymind.dev")

        val aliceDoc = createReadyDocument(aliceId, "Giáo trình OOP", version = 2)
        val otherAliceDoc = createReadyDocument(aliceId, "Giáo trình Giải tích", version = 2)
        val bobDoc = createReadyDocument(bobId, "Tài liệu bí mật của Bob", version = 2)
        val convId = createConversation(aliceToken, aliceDoc.id!!, "Hỏi đáp OOP")
        val initialUpdatedAt = chatSessionRepository.findById(convId).orElseThrow().updatedAt!!

        // Seed chunks across: valid (aliceDoc v2), stale version (aliceDoc v1), other doc (otherAliceDoc v2), other user (bobDoc v2)
        val validChunk1 = seedChunk(aliceDoc.id!!, aliceId, version = 2, pageNumber = 2, chunkIndex = 0, content = "OOP có 4 tính chất: đóng gói, kế thừa, đa hình và trừu tượng.", score = 0.91)
        val validChunk2 = seedChunk(aliceDoc.id!!, aliceId, version = 2, pageNumber = 4, chunkIndex = 1, content = "Đa hình cho phép cùng một giao diện có nhiều cách triển khai.", score = 0.78)
        seedChunk(aliceDoc.id!!, aliceId, version = 1, pageNumber = 9, chunkIndex = 0, content = "OLD_VERSION_LEAK", score = 0.99)
        seedChunk(otherAliceDoc.id!!, aliceId, version = 2, pageNumber = 7, chunkIndex = 0, content = "OTHER_DOC_LEAK", score = 0.99)
        seedChunk(bobDoc.id!!, bobId, version = 2, pageNumber = 8, chunkIndex = 0, content = "OTHER_USER_LEAK", score = 0.99)

        // Even if LLM text mentions a fake page number (page 999), backend citations MUST strictly reflect retrieved chunks (pages 2 and 4)!
        stubLlmService.nextAnswer.set("OOP gồm 4 tính chất cơ bản (theo trang 999 giả mạo).")
        Thread.sleep(25)

        val askResult = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"OOP có những tính chất nào?"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.role").value("ASSISTANT"))
            .andExpect(jsonPath("$.data.messageOrder").value(2))
            .andExpect(jsonPath("$.data.modelName").value("openai/gpt-4o-mini"))
            .andExpect(jsonPath("$.data.sources.length()").value(2))
            .andExpect(jsonPath("$.data.sources[0].pageNumber").value(2))
            .andExpect(jsonPath("$.data.sources[0].qdrantPointId").value(validChunk1.pointId.toString()))
            .andExpect(jsonPath("$.data.sources[0].documentName").value("Giáo trình OOP"))
            .andExpect(jsonPath("$.data.sources[0].processingVersion").value(2))
            .andExpect(jsonPath("$.data.sources[0].sourceOrder").value(1))
            .andExpect(jsonPath("$.data.sources[1].pageNumber").value(4))
            .andExpect(jsonPath("$.data.sources[1].qdrantPointId").value(validChunk2.pointId.toString()))
            .andReturn()

        // Verify prompt sent to OpenRouter has system guard + ONLY valid chunks (zero leaks from v1/other doc/other user!)
        val sentMessages = stubLlmService.lastMessages.get()
        assertEquals(LlmMessageRole.SYSTEM, sentMessages.first().role)
        assertTrue(sentMessages.first().content.contains("<document_context>"))
        val combinedPrompt = sentMessages.joinToString("\n") { it.content }
        assertTrue(combinedPrompt.contains("OOP có 4 tính chất"))
        assertFalse(combinedPrompt.contains("OLD_VERSION_LEAK"))
        assertFalse(combinedPrompt.contains("OTHER_DOC_LEAK"))
        assertFalse(combinedPrompt.contains("OTHER_USER_LEAK"))

        // Verify session updatedAt advanced
        val afterUpdatedAt = chatSessionRepository.findById(convId).orElseThrow().updatedAt!!
        assertTrue(afterUpdatedAt.isAfter(initialUpdatedAt))

        // Verify non-owner cannot ask in Alice's conversation -> 404
        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Try reading Alice chat"}""")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("CHAT_404"))

        val assistantMsgId = UUID.fromString(
            objectMapper.readTree(askResult.response.contentAsString).get("data").get("id").asString()
        )
        assertTrue(askResult.response.getHeader(HttpHeaders.LOCATION)!!.endsWith("/api/v1/messages/$assistantMsgId"))
    }

    @Test
    fun `sendMessage should return safe no-context fallback without calling LLM when no chunks match threshold`() {
        val (userId, token) = registerAndLogin("fallback-rag@studymind.dev")
        val doc = createReadyDocument(userId, "Empty Match Doc")
        val convId = createConversation(token, doc.id!!)

        // Seed only a low-relevance chunk below threshold (0.35)
        seedChunk(doc.id!!, userId, 1, 1, 0, "Irrelevant paragraph", score = 0.12)

        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Ai vô địch World Cup 2022?"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.role").value("ASSISTANT"))
            .andExpect(jsonPath("$.data.content").value("Tài liệu hiện tại không cung cấp đủ thông tin để trả lời câu hỏi này."))
            .andExpect(jsonPath("$.data.sources.length()").value(0))

        assertEquals(0, stubLlmService.callCount.get(), "OpenRouter LLM must NOT be called when no relevant chunks exist")
        assertEquals(2L, chatMessageRepository.countBySession_Id(convId))
    }

    @Test
    fun `AI service failure should return 503 without persisting partial USER or ASSISTANT rows or leaking secrets`() {
        val (userId, token) = registerAndLogin("ai-fail@studymind.dev")
        val doc = createReadyDocument(userId, "Resilience Doc")
        val convId = createConversation(token, doc.id!!)
        seedChunk(doc.id!!, userId, 1, 1, 0, "Relevant paragraph about resilience.", score = 0.88)

        stubLlmService.failWith.set(BusinessException(ErrorCode.LLM_SERVICE_ERROR, "Failed to generate AI response from OpenRouter service"))

        val res = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Giải thích resilience?"}""")
        )
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("AI_503_LLM"))
            .andReturn()

        assertFalse(res.response.contentAsString.contains("sk-or-"))
        assertEquals(0L, chatMessageRepository.countBySession_Id(convId), "No partial USER or ASSISTANT rows should exist on AI error")
        assertEquals(0L, messageSourceRepository.count())
    }

    @Test
    fun `history, message detail, and sources should work with pagination, ownership checks, and survive linked document deletion`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-hist@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-hist@studymind.dev")

        val doc = createReadyDocument(aliceId, "Cơ sở dữ liệu")
        val convId = createConversation(aliceToken, doc.id!!, "DB Chat")
        val chunk = seedChunk(doc.id!!, aliceId, 1, 3, 0, "ACID gồm Atomicity, Consistency, Isolation, Durability.", score = 0.93)

        stubLlmService.nextAnswer.set("ACID là 4 tính chất của transaction.")
        val turn1Res = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"ACID là gì?"}""")
        ).andExpect(status().isCreated).andReturn()
        val assistantMsg1Id = UUID.fromString(objectMapper.readTree(turn1Res.response.contentAsString).get("data").get("id").asString())

        // Second turn should include first turn in recentHistory sent to LLM
        stubLlmService.nextAnswer.set("Isolation cô lập các giao dịch đồng thời.")
        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Giải thích thêm Isolation?"}""")
        ).andExpect(status().isCreated)

        val secondTurnPrompt = stubLlmService.lastMessages.get()
        assertTrue(secondTurnPrompt.any { it.role == LlmMessageRole.USER && it.content == "ACID là gì?" })
        assertTrue(secondTurnPrompt.any { it.role == LlmMessageRole.ASSISTANT && it.content.contains("4 tính chất") })

        // Paginated history ordered chronologically (messageOrder 1, 2, 3, 4)
        mockMvc.perform(
            get("/api/v1/conversations/$convId/messages")
                .param("page", "0")
                .param("size", "2")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(4))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[0].role").value("USER"))
            .andExpect(jsonPath("$.data.content[0].messageOrder").value(1))
            .andExpect(jsonPath("$.data.content[1].role").value("ASSISTANT"))
            .andExpect(jsonPath("$.data.content[1].messageOrder").value(2))
            .andExpect(jsonPath("$.data.content[1].sources.length()").value(1))

        // Delete original document -> history, detail, and citation snapshots MUST survive with documentId = null!
        mockMvc.perform(
            delete("/api/v1/documents/${doc.id}")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        // Sending a new message after linked document deletion -> 409 CHAT_409_DOCUMENT_UNAVAILABLE
        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Hỏi tiếp sau khi xóa tài liệu"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("CHAT_409_DOCUMENT_UNAVAILABLE"))

        // Reading message detail and sources after doc deletion -> 200 OK with preserved snapshot!
        mockMvc.perform(
            get("/api/v1/messages/$assistantMsg1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.id").value(assistantMsg1Id.toString()))
            .andExpect(jsonPath("$.data.sources[0].documentId").doesNotExist())
            .andExpect(jsonPath("$.data.sources[0].documentName").value("Cơ sở dữ liệu"))
            .andExpect(jsonPath("$.data.sources[0].pageNumber").value(3))
            .andExpect(jsonPath("$.data.sources[0].qdrantPointId").value(chunk.pointId.toString()))

        mockMvc.perform(
            get("/api/v1/messages/$assistantMsg1Id/sources")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].documentName").value("Cơ sở dữ liệu"))

        // Non-owner cannot view message history, detail, or sources -> 404
        mockMvc.perform(
            get("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        mockMvc.perform(
            get("/api/v1/messages/$assistantMsg1Id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        mockMvc.perform(
            get("/api/v1/messages/$assistantMsg1Id/sources")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)
    }

    @Test
    fun `regenerate should update only latest ASSISTANT message without duplicating USER message and preserve old answer on AI failure`() {
        val (userId, token) = registerAndLogin("regen@studymind.dev")
        val (_, otherToken) = registerAndLogin("regen-other@studymind.dev")

        val doc = createReadyDocument(userId, "Mạng máy tính")
        val convId = createConversation(token, doc.id!!)
        seedChunk(doc.id!!, userId, 1, 1, 0, "TCP là giao thức hướng kết nối và tin cậy.", score = 0.89)

        // Turn 1
        stubLlmService.nextAnswer.set("Trả lời lượt 1")
        val turn1 = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"TCP là gì?"}""")
        ).andExpect(status().isCreated).andReturn()
        val firstAssistantId = UUID.fromString(objectMapper.readTree(turn1.response.contentAsString).get("data").get("id").asString())

        // Turn 2
        stubLlmService.nextAnswer.set("Trả lời lượt 2 ban đầu")
        val turn2 = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"UDP khác TCP ra sao?"}""")
        ).andExpect(status().isCreated).andReturn()
        val latestAssistantId = UUID.fromString(objectMapper.readTree(turn2.response.contentAsString).get("data").get("id").asString())

        // 1. Regenerating older ASSISTANT message -> 409 CHAT_409_REGENERATE
        mockMvc.perform(
            post("/api/v1/messages/$firstAssistantId/regenerate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("CHAT_409_REGENERATE"))

        // 2. Regenerating USER message -> 409 CHAT_409_REGENERATE
        val userMsgId = chatMessageRepository.findAllBySession_IdOrderByMessageOrderAsc(
            convId,
            org.springframework.data.domain.PageRequest.of(0, 10)
        ).content.first { it.role == MessageRole.USER }.id!!

        mockMvc.perform(
            post("/api/v1/messages/$userMsgId/regenerate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("CHAT_409_REGENERATE"))

        // 3. Non-owner regenerate -> 404
        mockMvc.perform(
            post("/api/v1/messages/$latestAssistantId/regenerate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $otherToken")
        ).andExpect(status().isNotFound)

        // 4. AI fails during regenerate -> 503 AND old answer + sources remain completely preserved!
        stubLlmService.failWith.set(BusinessException(ErrorCode.LLM_SERVICE_ERROR, "OpenRouter timeout"))
        mockMvc.perform(
            post("/api/v1/messages/$latestAssistantId/regenerate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isServiceUnavailable)

        val preserved = chatMessageRepository.findById(latestAssistantId).orElseThrow()
        assertEquals("Trả lời lượt 2 ban đầu", preserved.content)
        assertEquals(1, messageSourceRepository.findAllByMessage_IdOrderBySourceOrderAsc(latestAssistantId).size)

        // 5. Successful regenerate -> updates latest ASSISTANT message + sources without creating duplicate USER message
        stubLlmService.failWith.set(null)
        stubLlmService.nextAnswer.set("Trả lời lượt 2 mới chi tiết hơn.")
        stubLlmService.nextModel.set("anthropic/claude-3.5-sonnet")
        seedChunk(doc.id!!, userId, 1, 2, 1, "UDP là giao thức phi kết nối, độ trễ thấp.", score = 0.95)

        mockMvc.perform(
            post("/api/v1/messages/$latestAssistantId/regenerate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.id").value(latestAssistantId.toString()))
            .andExpect(jsonPath("$.data.content").value("Trả lời lượt 2 mới chi tiết hơn."))
            .andExpect(jsonPath("$.data.modelName").value("anthropic/claude-3.5-sonnet"))
            .andExpect(jsonPath("$.data.sources.length()").value(2))
            .andExpect(jsonPath("$.data.sources[0].pageNumber").value(2))

        // Message count stays strictly 4 (no duplicate USER message!)
        assertEquals(4L, chatMessageRepository.countBySession_Id(convId))
    }

    @Test
    fun `concurrent sendMessage requests on same conversation should allow strictly one 201 and reject the other with 409`() {
        val (userId, token) = registerAndLogin("race-chat@studymind.dev")
        val doc = createReadyDocument(userId, "Concurrency Doc")
        val convId = createConversation(token, doc.id!!)
        seedChunk(doc.id!!, userId, 1, 1, 0, "Locking prevents race conditions.", score = 0.9)
        stubLlmService.delayMs.set(350)

        val latch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val tasks = listOf(
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/conversations/$convId/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"content":"Câu hỏi đồng thời 1"}""")
                ).andReturn().response.status
            },
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/conversations/$convId/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"content":"Câu hỏi đồng thời 2"}""")
                ).andReturn().response.status
            }
        )

        val futures = tasks.map { pool.submit(it) }
        latch.countDown()
        val statuses = futures.map { it.get(10, TimeUnit.SECONDS) }.sorted()
        pool.shutdown()

        assertEquals(listOf(201, 409), statuses, "Exactly one concurrent request should succeed (201) and the other get 409")
        assertEquals(2L, chatMessageRepository.countBySession_Id(convId))
        assertNotNull(chatMessageRepository.findFirstBySession_IdOrderByMessageOrderDesc(convId))
    }

    @Test
    fun `all 5 chat and RAG endpoints should require valid Bearer JWT`() {
        val randomId = UUID.randomUUID()
        val requests = listOf(
            post("/api/v1/conversations/$randomId/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Hello"}"""),
            get("/api/v1/conversations/$randomId/messages"),
            get("/api/v1/messages/$randomId"),
            get("/api/v1/messages/$randomId/sources"),
            post("/api/v1/messages/$randomId/regenerate")
        )

        for (req in requests) {
            mockMvc.perform(req)
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("AUTH_401"))
        }
    }
}
