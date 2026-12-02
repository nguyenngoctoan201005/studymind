package com.studymind.backend.document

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
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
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
    DocumentSummaryIntegrationTest.FakeSummaryAiConfig::class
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
        "app.ai.summary.max-group-characters=220",
        "app.ai.summary.max-groups=10",
        "app.ai.summary.max-llm-calls=15",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class DocumentSummaryIntegrationTest {

    @TestConfiguration
    class FakeSummaryAiConfig {
        @Bean
        @Primary
        fun summaryFakeVectorStore(): StubSummaryVectorStore = StubSummaryVectorStore()

        @Bean
        @Primary
        fun summaryFakeLlm(): StubSummaryLlm = StubSummaryLlm()
    }

    class StubSummaryVectorStore : VectorStoreService {
        val chunks = CopyOnWriteArrayList<DocumentChunk>()
        val deleteCalls = AtomicInteger(0)

        fun reset() {
            chunks.clear()
            deleteCalls.set(0)
        }

        override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) {}
        override fun verifyDocumentVersionChunkCount(documentId: UUID, userId: UUID, processingVersion: Int, expectedCount: Int) {}

        override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) {
            deleteCalls.incrementAndGet()
            chunks.removeIf { it.documentId == documentId && it.userId == userId && it.processingVersion == processingVersion }
        }

        override fun deleteDocumentVectors(documentId: UUID, userId: UUID) {
            deleteCalls.incrementAndGet()
            chunks.removeIf { it.documentId == documentId && it.userId == userId }
        }

        override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long =
            chunks.count {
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
        ): List<RetrievedChunk> = emptyList()

        override fun getDocumentChunksOrdered(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            maxChunks: Int
        ): List<DocumentChunk> =
            chunks
                .filter { it.documentId == documentId && it.userId == userId && it.processingVersion == processingVersion }
                .sortedWith(compareBy<DocumentChunk>({ it.pageNumber }, { it.chunkIndex }))
                .take(maxChunks)
    }

    class StubSummaryLlm : LlmService {
        val callCount = AtomicInteger(0)
        val recordedPrompts = CopyOnWriteArrayList<List<LlmMessage>>()
        val nextResponse = AtomicReference("Bản tóm tắt mặc định từ tài liệu.")
        val nextModel = AtomicReference("openai/gpt-4o-mini")
        val failWith = AtomicReference<Throwable?>(null)
        val delayMs = AtomicInteger(0)
        val onCallHook = AtomicReference<(() -> Unit)?>(null)

        fun reset() {
            callCount.set(0)
            recordedPrompts.clear()
            nextResponse.set("Bản tóm tắt mặc định từ tài liệu.")
            nextModel.set("openai/gpt-4o-mini")
            failWith.set(null)
            delayMs.set(0)
            onCallHook.set(null)
        }

        override fun generate(messages: List<LlmMessage>): LlmResult {
            val idx = callCount.incrementAndGet()
            recordedPrompts.add(messages)
            onCallHook.get()?.invoke()
            val sleep = delayMs.get()
            if (sleep > 0) Thread.sleep(sleep.toLong())
            failWith.get()?.let { throw it }
            return LlmResult(
                content = "${nextResponse.get()} (#$idx)",
                modelName = nextModel.get()
            )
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
    @Autowired private lateinit var documentSummaryRepository: DocumentSummaryRepository
    @Autowired private lateinit var chatSessionRepository: ChatSessionRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var fileStorageService: FileStorageService
    @Autowired private lateinit var fakeVectorStore: StubSummaryVectorStore
    @Autowired private lateinit var fakeLlm: StubSummaryLlm

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        fakeVectorStore.reset()
        fakeLlm.reset()
        chatMessageRepository.deleteAll()
        chatSessionRepository.deleteAll()
        documentSummaryRepository.deleteAll()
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
                .content(objectMapper.writeValueAsString(mapOf("fullName" to "Summary Student", "email" to email, "password" to "StrongPass@123")))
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
                fileName = "summary-study.pdf",
                filePath = stored.relativePath,
                fileSize = stored.fileSize,
                contentType = stored.contentType,
                status = status,
                totalPages = if (status == DocumentStatus.READY) 5 else 1,
                totalChunks = if (status == DocumentStatus.READY) 5 else 0,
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
        content: String
    ) {
        fakeVectorStore.chunks.add(
            DocumentChunk(
                pointId = DocumentChunk.deterministicPointId(documentId, version, pageNumber, chunkIndex),
                chunkId = DocumentChunk.buildChunkId(documentId, version, pageNumber, chunkIndex),
                documentId = documentId,
                userId = userId,
                pageNumber = pageNumber,
                chunkIndex = chunkIndex,
                processingVersion = version,
                content = content,
                estimatedTokens = 20
            )
        )
    }

    @Test
    fun `create, cache reuse, get without LLM, regenerate, and version isolation should work cleanly`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-sum@studymind.dev")
        val (bobId, bobToken) = registerAndLogin("bob-sum@studymind.dev")

        val doc = createDocument(aliceId, "Cấu trúc dữ liệu", DocumentStatus.READY, version = 2)
        val otherDoc = createDocument(aliceId, "Tài liệu khác", DocumentStatus.READY, version = 2)
        val bobDoc = createDocument(bobId, "Tài liệu Bob", DocumentStatus.READY, version = 2)

        // Seed out-of-order chunks to verify sorting by (pageNumber, chunkIndex) + strict filtering
        seedChunk(doc.id!!, aliceId, version = 2, pageNumber = 2, chunkIndex = 1, content = "Trang 2: Cây nhị phân tìm kiếm (BST).")
        seedChunk(doc.id!!, aliceId, version = 2, pageNumber = 1, chunkIndex = 0, content = "Trang 1: Danh sách liên kết và ngăn xếp.")
        seedChunk(doc.id!!, aliceId, version = 1, pageNumber = 1, chunkIndex = 0, content = "STALE_VERSION_CONTENT")
        seedChunk(otherDoc.id!!, aliceId, version = 2, pageNumber = 1, chunkIndex = 0, content = "OTHER_DOC_CONTENT")
        seedChunk(bobDoc.id!!, bobId, version = 2, pageNumber = 1, chunkIndex = 0, content = "OTHER_USER_CONTENT")

        // 1. GET before any summary -> 404 DOC_404_SUMMARY (0 LLM calls)
        mockMvc.perform(
            get("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404_SUMMARY"))
        assertEquals(0, fakeLlm.callCount.get())

        // 2. POST creates summary -> 201 Created, 1 LLM call, ordered pages 1 -> 2, zero leaked chunks
        fakeLlm.nextResponse.set("Tóm tắt chi tiết Cấu trúc dữ liệu")
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.documentId").value(doc.id.toString()))
            .andExpect(jsonPath("$.data.summaryType").value("DETAILED"))
            .andExpect(jsonPath("$.data.content").value("Tóm tắt chi tiết Cấu trúc dữ liệu (#1)"))
            .andExpect(jsonPath("$.data.modelName").value("openai/gpt-4o-mini"))
            .andExpect(jsonPath("$.data.processingVersion").value(2))
            .andExpect(jsonPath("$.data.stale").value(false))

        assertEquals(1, fakeLlm.callCount.get())
        val promptText = fakeLlm.recordedPrompts.first().joinToString("\n") { it.content }
        assertTrue(promptText.indexOf("Trang 1: Danh sách liên kết") < promptText.indexOf("Trang 2: Cây nhị phân"))
        assertFalse(promptText.contains("STALE_VERSION_CONTENT"))
        assertFalse(promptText.contains("OTHER_DOC_CONTENT"))
        assertFalse(promptText.contains("OTHER_USER_CONTENT"))

        // 3. Second POST without regenerate -> returns cached 200 OK with ZERO additional LLM calls!
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content").value("Tóm tắt chi tiết Cấu trúc dữ liệu (#1)"))
        assertEquals(1, fakeLlm.callCount.get())

        // 4. GET saved summary -> 200 OK, ZERO LLM calls
        mockMvc.perform(
            get("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content").value("Tóm tắt chi tiết Cấu trúc dữ liệu (#1)"))
        assertEquals(1, fakeLlm.callCount.get())

        // 5. Regenerate fails with LLM 503 -> old summary MUST remain untouched!
        fakeLlm.failWith.set(BusinessException(ErrorCode.LLM_SERVICE_ERROR, "OpenRouter unavailable"))
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .param("regenerate", "true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("AI_503_LLM"))

        mockMvc.perform(
            get("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content").value("Tóm tắt chi tiết Cấu trúc dữ liệu (#1)"))

        // 6. Regenerate succeeds via JSON body -> 200 OK, updates row in place
        fakeLlm.failWith.set(null)
        fakeLlm.nextResponse.set("Tóm tắt mới đã tạo lại")
        fakeLlm.nextModel.set("anthropic/claude-3.5-sonnet")
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"regenerate":true,"summaryType":"DETAILED"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content").value("Tóm tắt mới đã tạo lại (#3)"))
            .andExpect(jsonPath("$.data.modelName").value("anthropic/claude-3.5-sonnet"))
        assertEquals(1, documentSummaryRepository.findAllByDocument_Id(doc.id!!).size)

        // 7. Non-owner cannot POST, GET, or DELETE -> 404 DOC_404
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        mockMvc.perform(
            get("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        mockMvc.perform(
            delete("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)
    }

    @Test
    fun `long document should use map-reduce grouping across all ordered chunks and synthesize final summary`() {
        val (userId, token) = registerAndLogin("long-sum@studymind.dev")
        val doc = createDocument(userId, "Giáo trình Hệ điều hành", DocumentStatus.READY, version = 1)

        // With max-group-characters=220, 4 chunks of ~140 chars each will produce 4 map groups + 1 reduce call = 5 LLM calls
        for (page in 1..4) {
            seedChunk(
                documentId = doc.id!!,
                userId = userId,
                version = 1,
                pageNumber = page,
                chunkIndex = page - 1,
                content = "Chương $page trình bày chi tiết về quản lý tiến trình, bộ nhớ ảo, lập lịch CPU và đồng bộ hóa luồng trong hệ điều hành hiện đại (mã phần P$page)."
            )
        }

        fakeLlm.nextResponse.set("Tóm tắt nhóm/tổng hợp")
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .param("summaryType", "KEY_POINTS")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.summaryType").value("KEY_POINTS"))
            .andExpect(jsonPath("$.data.content").value("Tóm tắt nhóm/tổng hợp (#5)"))

        assertEquals(5, fakeLlm.callCount.get(), "Expected 4 map calls + 1 reduce synthesis call")
        val finalReducePrompt = fakeLlm.recordedPrompts.last().joinToString("\n") { it.content }
        assertTrue(finalReducePrompt.contains("Phần 1/4"))
        assertTrue(finalReducePrompt.contains("Phần 4/4"))
    }

    @Test
    fun `should reject non-READY documents, handle stale version change during generation, and block concurrent requests`() {
        val (userId, token) = registerAndLogin("guard-sum@studymind.dev")

        val uploaded = createDocument(userId, "Uploaded Doc", DocumentStatus.UPLOADED)
        val processing = createDocument(userId, "Processing Doc", DocumentStatus.PROCESSING)
        val failed = createDocument(userId, "Failed Doc", DocumentStatus.FAILED)

        for (doc in listOf(uploaded, processing, failed)) {
            mockMvc.perform(
                post("/api/v1/documents/${doc.id}/summary")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            )
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.code").value("DOC_409_NOT_READY"))
        }

        // Stale version guard: if document processingVersion advances while LLM is executing -> 409 DOC_409_SUMMARY_STALE
        val staleDoc = createDocument(userId, "Version Bump Doc", DocumentStatus.READY, version = 1)
        seedChunk(staleDoc.id!!, userId, 1, 1, 0, "Version 1 content for summary.")
        fakeLlm.onCallHook.set {
            val entity = documentRepository.findById(staleDoc.id!!).orElseThrow()
            entity.processingVersion = 2
            documentRepository.saveAndFlush(entity)
        }

        mockMvc.perform(
            post("/api/v1/documents/${staleDoc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DOC_409_SUMMARY_STALE"))
        assertTrue(documentSummaryRepository.findAllByDocument_Id(staleDoc.id!!).isEmpty())

        // Concurrent POST requests on same document -> strictly one 201 and one 409 DOC_409_SUMMARY_GENERATING
        fakeLlm.reset()
        fakeLlm.delayMs.set(350)
        val raceDoc = createDocument(userId, "Race Doc", DocumentStatus.READY, version = 1)
        seedChunk(raceDoc.id!!, userId, 1, 1, 0, "Concurrent summarization test content.")

        val latch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val tasks = listOf(
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/documents/${raceDoc.id}/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                ).andReturn().response.status
            },
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/documents/${raceDoc.id}/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                ).andReturn().response.status
            }
        )
        val futures = tasks.map { pool.submit(it) }
        latch.countDown()
        val statuses = futures.map { it.get(10, TimeUnit.SECONDS) }.sorted()
        pool.shutdown()

        assertEquals(listOf(201, 409), statuses, "One concurrent summary request should succeed (201) and the other receive 409")
        assertEquals(1, documentSummaryRepository.findAllByDocument_Id(raceDoc.id!!).size)
    }

    @Test
    fun `delete summary should keep PDF, document, Qdrant vectors, and chat history intact, while deleting document cascades summary`() {
        val (userId, token) = registerAndLogin("del-sum@studymind.dev")
        val doc = createDocument(userId, "Delete Preservation Doc", DocumentStatus.READY, version = 1)
        seedChunk(doc.id!!, userId, 1, 1, 0, "Important content preserved after summary delete.")

        // Create chat session + message referencing user to ensure chat history is untouched
        val user = userRepository.findById(userId).orElseThrow()
        val session = chatSessionRepository.saveAndFlush(ChatSession(user = user, title = "Keep Chat"))
        val msg = chatMessageRepository.saveAndFlush(
            ChatMessage(session = session, role = MessageRole.USER, content = "Hello", messageOrder = 1)
        )

        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isCreated)

        // Delete summary -> 204
        mockMvc.perform(
            delete("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isNoContent)

        assertTrue(documentSummaryRepository.findAllByDocument_Id(doc.id!!).isEmpty())
        assertTrue(documentRepository.existsById(doc.id!!))
        assertTrue(fileStorageService.exists(doc.filePath))
        assertEquals(0, fakeVectorStore.deleteCalls.get(), "Deleting summary must NEVER delete Qdrant vectors")
        assertEquals(1L, fakeVectorStore.countDocumentVectors(doc.id!!, userId, 1))
        assertTrue(chatMessageRepository.existsById(msg.id!!))

        // Re-create summary, then delete parent Document -> DocumentSummary cascades cleanly!
        mockMvc.perform(
            post("/api/v1/documents/${doc.id}/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isCreated)
        assertEquals(1, documentSummaryRepository.findAllByDocument_Id(doc.id!!).size)

        mockMvc.perform(
            delete("/api/v1/documents/${doc.id}")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isNoContent)
        assertTrue(documentSummaryRepository.findAllByDocument_Id(doc.id!!).isEmpty())
    }

    @Test
    fun `all 3 document summary endpoints should require valid Bearer JWT`() {
        val randomId = UUID.randomUUID()
        val requests = listOf(
            post("/api/v1/documents/$randomId/summary"),
            get("/api/v1/documents/$randomId/summary"),
            delete("/api/v1/documents/$randomId/summary")
        )
        for (req in requests) {
            mockMvc.perform(req)
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("AUTH_401"))
        }
    }
}
