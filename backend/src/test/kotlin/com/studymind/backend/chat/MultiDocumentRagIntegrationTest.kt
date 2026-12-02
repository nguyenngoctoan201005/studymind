package com.studymind.backend.chat

import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.llm.LlmMessage
import com.studymind.backend.ai.llm.LlmResult
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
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
    MultiDocumentRagIntegrationTest.FakeMultiDocAiConfig::class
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
        "app.ai.rag.max-documents-per-conversation=3",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class MultiDocumentRagIntegrationTest {

    @TestConfiguration
    class FakeMultiDocAiConfig {
        @Bean
        @Primary
        fun multiDocFakeEmbedding(): CountingEmbeddingStub = CountingEmbeddingStub()

        @Bean
        @Primary
        fun multiDocFakeVectorStore(): MultiDocVectorStoreStub = MultiDocVectorStoreStub()

        @Bean
        @Primary
        fun multiDocFakeLlm(): MultiDocLlmStub = MultiDocLlmStub()
    }

    class CountingEmbeddingStub : EmbeddingService {
        val callCount = AtomicInteger(0)

        fun reset() {
            callCount.set(0)
        }

        override fun embedTexts(texts: List<String>): List<FloatArray> {
            callCount.incrementAndGet()
            return texts.map { FloatArray(1024) { 0.05f } }
        }
    }

    class MultiDocVectorStoreStub : VectorStoreService {
        val indexedChunks = CopyOnWriteArrayList<RetrievedChunk>()

        fun reset() {
            indexedChunks.clear()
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
        ): List<DocumentChunk> = emptyList()
    }

    class MultiDocLlmStub : LlmService {
        val callCount = AtomicInteger(0)
        val lastPrompt = AtomicReference<List<LlmMessage>>(emptyList())
        val nextAnswer = AtomicReference("Tổng hợp từ nhiều tài liệu.")
        val delayMs = AtomicInteger(0)
        val onCallHook = AtomicReference<(() -> Unit)?>(null)
        val startedLatch = AtomicReference<CountDownLatch?>(null)

        fun reset() {
            callCount.set(0)
            lastPrompt.set(emptyList())
            nextAnswer.set("Tổng hợp từ nhiều tài liệu.")
            delayMs.set(0)
            onCallHook.set(null)
            startedLatch.set(null)
        }

        override fun generate(messages: List<LlmMessage>): LlmResult {
            callCount.incrementAndGet()
            lastPrompt.set(messages)
            startedLatch.get()?.countDown()
            onCallHook.get()?.invoke()
            val sleep = delayMs.get()
            if (sleep > 0) Thread.sleep(sleep.toLong())
            return LlmResult(content = nextAnswer.get(), modelName = "openai/gpt-4o-mini")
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
    @Autowired private lateinit var embeddingStub: CountingEmbeddingStub
    @Autowired private lateinit var vectorStub: MultiDocVectorStoreStub
    @Autowired private lateinit var llmStub: MultiDocLlmStub

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        embeddingStub.reset()
        vectorStub.reset()
        llmStub.reset()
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
                .content(objectMapper.writeValueAsString(mapOf("fullName" to "MultiDoc User", "email" to email, "password" to "StrongPass@123")))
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

    private fun createDocument(
        ownerId: UUID,
        title: String,
        status: DocumentStatus = DocumentStatus.READY,
        version: Int = 1
    ): Document {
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
                status = status,
                totalPages = if (status == DocumentStatus.READY) 5 else 1,
                totalChunks = if (status == DocumentStatus.READY) 4 else 0,
                processingVersion = version,
                processedAt = if (status == DocumentStatus.READY) Instant.now() else null
            )
        )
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
        vectorStub.indexedChunks.add(chunk)
        return chunk
    }

    @Test
    fun `create and update conversation documents should validate ownership, READY status, duplicates, and max limit atomically`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-multi@studymind.dev")
        val (bobId, bobToken) = registerAndLogin("bob-multi@studymind.dev")

        val doc1 = createDocument(aliceId, "Bài giảng SQL", DocumentStatus.READY)
        val doc2 = createDocument(aliceId, "Bài giảng NoSQL", DocumentStatus.READY)
        val doc3 = createDocument(aliceId, "Bài giảng Distributed DB", DocumentStatus.READY)
        val doc4 = createDocument(aliceId, "Bài giảng Cloud DB", DocumentStatus.READY)
        val docNotReady = createDocument(aliceId, "Chưa xử lý", DocumentStatus.UPLOADED)
        val bobDoc = createDocument(bobId, "Tài liệu Bob", DocumentStatus.READY)

        // 1. Reject duplicates -> 400
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc1.id, doc1.id))))
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // 2. Reject exceeding max-documents-per-conversation (configured = 3) -> 400
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc1.id, doc2.id, doc3.id, doc4.id))))
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // 3. Reject if any doc is non-READY -> 409 DOC_409_NOT_READY
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc1.id, docNotReady.id))))
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DOC_409_NOT_READY"))

        // 4. Reject if any doc belongs to another user -> 404 DOC_404
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc1.id, bobDoc.id))))
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404"))

        // 5. Create valid multi-doc conversation with 2 documents -> 201 Created
        val createRes = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc1.id, doc2.id))))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.title").value("Bài giảng SQL (+1 tài liệu)"))
            .andExpect(jsonPath("$.data.documentIds.length()").value(2))
            .andExpect(jsonPath("$.data.documents.length()").value(2))
            .andReturn()
        val convId = UUID.fromString(objectMapper.readTree(createRes.response.contentAsString).get("data").get("id").asString())

        // 6. GET /conversations/{id}/documents -> returns both docs; non-owner gets 404
        mockMvc.perform(
            get("/api/v1/conversations/$convId/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(2))

        mockMvc.perform(
            get("/api/v1/conversations/$convId/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        // 7. PUT /conversations/{id}/documents with invalid doc fails atomically WITHOUT altering existing links!
        mockMvc.perform(
            put("/api/v1/conversations/$convId/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc3.id, docNotReady.id))))
        ).andExpect(status().isConflict)

        assertEquals(2, chatSessionDocumentRepository.findAllBySession_Id(convId).size)
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(convId, doc1.id!!))
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(convId, doc2.id!!))

        // 8. Valid PUT replaces links cleanly to [doc2, doc3]
        mockMvc.perform(
            put("/api/v1/conversations/$convId/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc2.id, doc3.id))))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.length()").value(2))

        assertFalse(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(convId, doc1.id!!))
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(convId, doc2.id!!))
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(convId, doc3.id!!))

        // 9. GET /conversations list returns all linked documents without N+1
        mockMvc.perform(
            get("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content[0].documents.length()").value(2))
            .andExpect(jsonPath("$.data.content[0].documentIds.length()").value(2))
    }

    @Test
    fun `multi-doc RAG should embed once, call LLM once, retrieve strictly in scope, cite multiple docs, and regenerate on updated scope`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-multirag@studymind.dev")
        val (bobId, _) = registerAndLogin("bob-multirag@studymind.dev")

        val docSql = createDocument(aliceId, "Giáo trình SQL", DocumentStatus.READY, version = 2)
        val docNoSql = createDocument(aliceId, "Giáo trình NoSQL", DocumentStatus.READY, version = 1)
        val docUnlinked = createDocument(aliceId, "Tài liệu ngoài hội thoại", DocumentStatus.READY, version = 1)
        val bobDoc = createDocument(bobId, "Tài liệu Bob", DocumentStatus.READY, version = 1)

        // Seed chunks: valid (docSql v2, docNoSql v1) + out-of-scope (docSql stale v1, docUnlinked, bobDoc)
        val sqlChunk = seedChunk(docSql.id!!, aliceId, version = 2, pageNumber = 3, chunkIndex = 0, content = "SQL hỗ trợ chuẩn ACID và schema cố định.", score = 0.94)
        val noSqlChunk = seedChunk(docNoSql.id!!, aliceId, version = 1, pageNumber = 5, chunkIndex = 0, content = "NoSQL ưu tiên mở rộng ngang và schema linh hoạt.", score = 0.89)
        seedChunk(docSql.id!!, aliceId, version = 1, pageNumber = 1, chunkIndex = 0, content = "STALE_SQL_V1_LEAK", score = 0.99)
        seedChunk(docUnlinked.id!!, aliceId, version = 1, pageNumber = 1, chunkIndex = 0, content = "UNLINKED_DOC_LEAK", score = 0.99)
        seedChunk(bobDoc.id!!, bobId, version = 1, pageNumber = 1, chunkIndex = 0, content = "BOB_USER_LEAK", score = 0.99)

        val convRes = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(docSql.id, docNoSql.id), "title" to "So sánh SQL & NoSQL")))
        ).andExpect(status().isCreated).andReturn()
        val convId = UUID.fromString(objectMapper.readTree(convRes.response.contentAsString).get("data").get("id").asString())

        // 1. Send multi-doc question -> 1 embedding call, 1 LLM call, citations from BOTH docSql & docNoSql!
        llmStub.nextAnswer.set("SQL dùng schema cố định chuẩn ACID, trong khi NoSQL linh hoạt và mở rộng ngang.")
        val askRes = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"So sánh SQL và NoSQL?"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.sources.length()").value(2))
            .andExpect(jsonPath("$.data.sources[0].documentId").value(docSql.id.toString()))
            .andExpect(jsonPath("$.data.sources[0].documentName").value("Giáo trình SQL"))
            .andExpect(jsonPath("$.data.sources[0].pageNumber").value(3))
            .andExpect(jsonPath("$.data.sources[0].qdrantPointId").value(sqlChunk.pointId.toString()))
            .andExpect(jsonPath("$.data.sources[0].processingVersion").value(2))
            .andExpect(jsonPath("$.data.sources[1].documentId").value(docNoSql.id.toString()))
            .andExpect(jsonPath("$.data.sources[1].documentName").value("Giáo trình NoSQL"))
            .andExpect(jsonPath("$.data.sources[1].pageNumber").value(5))
            .andExpect(jsonPath("$.data.sources[1].qdrantPointId").value(noSqlChunk.pointId.toString()))
            .andReturn()

        val assistantMsgId = UUID.fromString(objectMapper.readTree(askRes.response.contentAsString).get("data").get("id").asString())
        assertEquals(1, embeddingStub.callCount.get(), "Question must be embedded only ONCE across multiple documents")
        assertEquals(1, llmStub.callCount.get(), "LLM must be called only ONCE regardless of document count")

        val promptCombined = llmStub.lastPrompt.get().joinToString("\n") { it.content }
        assertTrue(promptCombined.contains("Tài liệu: Giáo trình SQL | Trang 3"))
        assertTrue(promptCombined.contains("Tài liệu: Giáo trình NoSQL | Trang 5"))
        assertFalse(promptCombined.contains("STALE_SQL_V1_LEAK"))
        assertFalse(promptCombined.contains("UNLINKED_DOC_LEAK"))
        assertFalse(promptCombined.contains("BOB_USER_LEAK"))

        // 2. Replace linked documents to ONLY [docNoSql] -> existing message & citations stay intact, regenerate uses new scope!
        mockMvc.perform(
            put("/api/v1/conversations/$convId/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(docNoSql.id))))
        ).andExpect(status().isOk)

        // Old citations remain preserved before regenerate
        assertEquals(2, messageSourceRepository.findAllByMessage_IdOrderBySourceOrderAsc(assistantMsgId).size)

        // Regenerate now runs strictly in [docNoSql] scope!
        llmStub.nextAnswer.set("Theo tài liệu NoSQL, hệ thống ưu tiên mở rộng ngang.")
        mockMvc.perform(
            post("/api/v1/messages/$assistantMsgId/regenerate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.sources.length()").value(1))
            .andExpect(jsonPath("$.data.sources[0].documentId").value(docNoSql.id.toString()))
            .andExpect(jsonPath("$.data.sources[0].documentName").value("Giáo trình NoSQL"))
        assertEquals(2L, chatMessageRepository.countBySession_Id(convId))
    }

    @Test
    fun `should handle deleted docs gracefully, block PUT during active generation, and guard against scope drift`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-multiedge@studymind.dev")

        val doc1 = createDocument(aliceId, "Doc One", DocumentStatus.READY, version = 1)
        val doc2 = createDocument(aliceId, "Doc Two", DocumentStatus.READY, version = 1)
        val doc3 = createDocument(aliceId, "Doc Three", DocumentStatus.READY, version = 1)
        seedChunk(doc1.id!!, aliceId, 1, 1, 0, "Content from Doc One.", 0.91)
        seedChunk(doc2.id!!, aliceId, 1, 2, 0, "Content from Doc Two.", 0.87)

        val convRes = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc1.id, doc2.id))))
        ).andExpect(status().isCreated).andReturn()
        val convId = UUID.fromString(objectMapper.readTree(convRes.response.contentAsString).get("data").get("id").asString())

        // 1. Block PUT /documents while a message is actively generating -> 409 CHAT_409_GENERATING
        val llmStarted = CountDownLatch(1)
        llmStub.startedLatch.set(llmStarted)
        llmStub.delayMs.set(400)

        val pool = Executors.newFixedThreadPool(2)
        val askFuture = pool.submit(Callable {
            mockMvc.perform(
                post("/api/v1/conversations/$convId/messages")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"content":"Câu hỏi đang chạy"}""")
            ).andReturn().response.status
        })
        assertTrue(llmStarted.await(5, TimeUnit.SECONDS))
        val putStatus = mockMvc.perform(
            put("/api/v1/conversations/$convId/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc3.id))))
        ).andReturn().response.status
        val askStatus = askFuture.get(10, TimeUnit.SECONDS)
        pool.shutdown()

        assertEquals(201, askStatus)
        assertEquals(409, putStatus, "PUT /documents must be blocked with 409 while response generation is active")

        // 2. Scope drift guard: if a linked doc's processingVersion changes during LLM call -> 409 CHAT_409_SCOPE_CHANGED
        llmStub.reset()
        llmStub.onCallHook.set {
            val entity = documentRepository.findById(doc1.id!!).orElseThrow()
            entity.processingVersion = 2
            documentRepository.saveAndFlush(entity)
        }
        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Câu hỏi gặp scope drift"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("CHAT_409_SCOPE_CHANGED"))
        assertEquals(2L, chatMessageRepository.countBySession_Id(convId))

        // 3. Delete doc1 -> RAG still works using remaining READY doc2 while preserving old messages!
        llmStub.reset()
        mockMvc.perform(
            delete("/api/v1/documents/${doc1.id}")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Hỏi với doc2 còn lại"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.sources.length()").value(1))
            .andExpect(jsonPath("$.data.sources[0].documentId").value(doc2.id.toString()))

        // 4. Delete doc2 as well -> 0 active READY docs remain -> 409 CHAT_409_DOCUMENT_UNAVAILABLE
        mockMvc.perform(
            delete("/api/v1/documents/${doc2.id}")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            post("/api/v1/conversations/$convId/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"content":"Không còn tài liệu nào"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("CHAT_409_DOCUMENT_UNAVAILABLE"))

        // History still readable (4 messages preserved!)
        assertEquals(4L, chatMessageRepository.countBySession_Id(convId))
    }

    @Test
    fun `new multi-document endpoints should require valid Bearer JWT`() {
        val randomId = UUID.randomUUID()
        mockMvc.perform(get("/api/v1/conversations/$randomId/documents"))
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.code").value("AUTH_401"))

        mockMvc.perform(
            put("/api/v1/conversations/$randomId/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentIds":["$randomId"]}""")
        )
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.code").value("AUTH_401"))
    }
}
