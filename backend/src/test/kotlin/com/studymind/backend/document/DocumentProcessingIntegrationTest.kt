package com.studymind.backend.document

import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.service.ClaimedProcessingJob
import com.studymind.backend.document.service.DocumentProcessingRecoveryService
import com.studymind.backend.document.service.DocumentProcessingStateService
import com.studymind.backend.document.service.DocumentProcessingWorker
import com.studymind.backend.document.service.DocumentService
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.storage.service.FileStorageService
import com.studymind.backend.user.repository.UserRepository
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.ObjectMapper
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(
    TestDatabaseConnectionGuardConfig::class,
    DocumentProcessingIntegrationTest.FakeAiTestConfig::class
)
@TestPropertySource(
    properties = [
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVm",
        "app.security.jwt.issuer=studymind",
        "app.security.jwt.audience=studymind-api",
        "app.security.jwt.access-token-expiration=15m",
        "app.security.jwt.refresh-token-expiration=7d",
        "app.security.cors.allowed-origins=http://localhost:3000",
        "app.document.processing.auto-process-on-upload=true",
        "app.document.processing.recovery-enabled=false",
        "app.document.processing.chunk-size-tokens=40",
        "app.document.processing.chunk-overlap-tokens=10",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class DocumentProcessingIntegrationTest {

    @TestConfiguration
    class FakeAiTestConfig {

        @Bean
        @Primary
        fun fakeEmbeddingService(): InMemoryFakeEmbeddingService = InMemoryFakeEmbeddingService()

        @Bean
        @Primary
        fun fakeVectorStoreService(): InMemoryFakeVectorStoreService = InMemoryFakeVectorStoreService()
    }

    class InMemoryFakeEmbeddingService : EmbeddingService {
        val callCount = AtomicInteger(0)
        val failWith = AtomicReference<Throwable?>(null)
        val delayMs = AtomicInteger(0)

        fun reset() {
            callCount.set(0)
            failWith.set(null)
            delayMs.set(0)
        }

        override fun embedTexts(texts: List<String>): List<FloatArray> {
            callCount.incrementAndGet()
            val sleep = delayMs.get()
            if (sleep > 0) Thread.sleep(sleep.toLong())
            failWith.get()?.let { throw it }
            return texts.map { text ->
                val vec = FloatArray(1024) { idx -> ((text.hashCode() + idx) % 100) / 100f + 0.01f }
                vec
            }
        }
    }

    data class StoredVectorRecord(
        val chunk: DocumentChunk,
        val embedding: FloatArray
    )

    class InMemoryFakeVectorStoreService : VectorStoreService {
        val store = ConcurrentHashMap<UUID, StoredVectorRecord>()
        val failUpsert = AtomicBoolean(false)
        val failVerify = AtomicBoolean(false)
        val failDelete = AtomicBoolean(false)

        fun reset() {
            store.clear()
            failUpsert.set(false)
            failVerify.set(false)
            failDelete.set(false)
        }

        override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) {
            if (failUpsert.get()) {
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Simulated Qdrant upsert outage")
            }
            chunks.indices.forEach { i ->
                store[chunks[i].pointId] = StoredVectorRecord(chunks[i], embeddings[i])
            }
        }

        override fun verifyDocumentVersionChunkCount(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            expectedCount: Int
        ) {
            if (failVerify.get()) {
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Simulated Qdrant verify mismatch")
            }
            val actual = countDocumentVectors(documentId, userId, processingVersion)
            if (actual != expectedCount.toLong()) {
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Count mismatch: expected $expectedCount, got $actual")
            }
        }

        override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) {
            if (failDelete.get()) {
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Simulated Qdrant delete outage")
            }
            store.entries.removeIf { (_, rec) ->
                rec.chunk.documentId == documentId &&
                    rec.chunk.userId == userId &&
                    rec.chunk.processingVersion == processingVersion
            }
        }

        override fun deleteDocumentVectors(documentId: UUID, userId: UUID) {
            if (failDelete.get()) {
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Simulated Qdrant delete outage")
            }
            store.entries.removeIf { (_, rec) ->
                rec.chunk.documentId == documentId && rec.chunk.userId == userId
            }
        }

        override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long =
            store.values.count { rec ->
                rec.chunk.documentId == documentId &&
                    rec.chunk.userId == userId &&
                    (processingVersion == null || rec.chunk.processingVersion == processingVersion)
            }.toLong()

        override fun searchMultiDocumentChunks(
            queryVector: FloatArray,
            userId: UUID,
            documentScopes: List<DocumentVectorScope>,
            topK: Int,
            similarityThreshold: Double
        ): List<RetrievedChunk> {
            val allowed = documentScopes.associate { it.documentId to it.processingVersion }
            return store.values
                .filter { rec -> rec.chunk.userId == userId && allowed[rec.chunk.documentId] == rec.chunk.processingVersion }
                .take(topK)
                .map { rec ->
                    RetrievedChunk(
                        pointId = rec.chunk.pointId,
                        chunkId = rec.chunk.chunkId,
                        documentId = rec.chunk.documentId,
                        userId = rec.chunk.userId,
                        pageNumber = rec.chunk.pageNumber,
                        chunkIndex = rec.chunk.chunkIndex,
                        processingVersion = rec.chunk.processingVersion,
                        content = rec.chunk.content,
                        score = 0.85
                    )
                }
        }

        override fun getDocumentChunksOrdered(
            documentId: UUID,
            userId: UUID,
            processingVersion: Int,
            maxChunks: Int
        ): List<DocumentChunk> =
            store.values
                .map { it.chunk }
                .filter { it.documentId == documentId && it.userId == userId && it.processingVersion == processingVersion }
                .sortedWith(compareBy<DocumentChunk>({ it.pageNumber }, { it.chunkIndex }))
                .take(maxChunks)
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
    @Autowired private lateinit var fileStorageService: FileStorageService
    @Autowired private lateinit var documentService: DocumentService
    @Autowired private lateinit var processingWorker: DocumentProcessingWorker
    @Autowired private lateinit var processingStateService: DocumentProcessingStateService
    @Autowired private lateinit var recoveryService: DocumentProcessingRecoveryService
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @Autowired private lateinit var fakeEmbeddingService: InMemoryFakeEmbeddingService
    @Autowired private lateinit var fakeVectorStoreService: InMemoryFakeVectorStoreService

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        waitForActiveWorkers()
        fakeEmbeddingService.reset()
        fakeVectorStoreService.reset()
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

    private fun waitForActiveWorkers() {
        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline) {
            val anyProcessing = documentRepository.findAll().any { processingWorker.isJobActive(it.id!!) }
            if (!anyProcessing) return
            Thread.sleep(25)
        }
    }

    private fun awaitDocumentStatus(docId: UUID, expected: DocumentStatus, timeoutMs: Long = 8000): DocumentStatus {
        val deadline = System.currentTimeMillis() + timeoutMs
        var current: DocumentStatus = DocumentStatus.UPLOADED
        while (System.currentTimeMillis() < deadline) {
            val doc = documentRepository.findById(docId).orElse(null)
            if (doc != null) {
                current = doc.status
                if (current == expected && !processingWorker.isJobActive(docId)) {
                    return current
                }
            }
            Thread.sleep(30)
        }
        return current
    }

    private fun createTextPdf(pages: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            val font = PDType1Font(Standard14Fonts.FontName.HELVETICA)
            for (pageText in pages) {
                val page = PDPage()
                doc.addPage(page)
                if (pageText.isNotBlank()) {
                    PDPageContentStream(doc, page).use { stream ->
                        stream.beginText()
                        stream.setFont(font, 11f)
                        stream.setLeading(14f)
                        stream.newLineAtOffset(40f, 740f)
                        for (line in pageText.chunked(80)) {
                            stream.showText(line)
                            stream.newLine()
                        }
                        stream.endText()
                    }
                }
            }
            doc.save(out)
        }
        return out.toByteArray()
    }

    private fun registerAndLogin(email: String): Pair<UUID, String> {
        val regRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("fullName" to "Test User", "email" to email, "password" to "StrongPass@123")))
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

    private fun uploadPdf(token: String, pdfBytes: ByteArray, fileName: String = "study.pdf"): UUID {
        val res = mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", fileName, "application/pdf", pdfBytes))
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isCreated).andReturn()
        return UUID.fromString(objectMapper.readTree(res.response.contentAsString).get("data").get("id").asString())
    }

    @Test
    fun `upload commit should automatically trigger async pipeline and transition document to READY with vectors`() {
        val (userId, token) = registerAndLogin("auto-ready@studymind.dev")
        val pdfBytes = createTextPdf(
            listOf(
                "Page one introduces databases, ACID transactions, indexing, and query optimization in PostgreSQL.",
                "Page two explains vector similarity search, cosine distance, and dense embeddings in Qdrant."
            )
        )

        val docId = uploadPdf(token, pdfBytes, "db-rag.pdf")
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(docId, DocumentStatus.READY))

        mockMvc.perform(
            get("/api/v1/documents/$docId/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.documentId").value(docId.toString()))
            .andExpect(jsonPath("$.data.status").value("READY"))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.totalChunks").value(2))
            .andExpect(jsonPath("$.data.processingVersion").value(1))
            .andExpect(jsonPath("$.data.processedAt").isNotEmpty)
            .andExpect(jsonPath("$.data.errorMessage").doesNotExist())

        assertEquals(2L, fakeVectorStoreService.countDocumentVectors(docId, userId, 1))
        assertEquals(1, fakeEmbeddingService.callCount.get(), "Embedding must be invoked only once without double-embedding")
    }

    @Test
    fun `upload rollback must NOT trigger processing pipeline or create vectors`() {
        val nonExistentUserId = UUID.randomUUID()
        val pdfBytes = createTextPdf(listOf("Content that must never be processed because upload rolls back."))
        val filePart = MockMultipartFile("file", "rollback.pdf", "application/pdf", pdfBytes)

        assertThrows<Exception> {
            documentService.uploadDocument(nonExistentUserId, filePart, "Rollback Doc")
        }

        Thread.sleep(200)
        assertEquals(0, fakeEmbeddingService.callCount.get())
        assertTrue(fakeVectorStoreService.store.isEmpty())
    }

    @Test
    fun `upload should succeed even when AI fails, mark FAILED with safe error, and retry should succeed without duplicate vectors`() {
        val (userId, token) = registerAndLogin("retry-flow@studymind.dev")
        val (_, otherToken) = registerAndLogin("retry-other@studymind.dev")
        val pdfBytes = createTextPdf(
            listOf("First page of software architecture notes covering modular monoliths and clean boundaries.")
        )

        // Fail Qdrant verification after upsert to simulate partial failure requiring cleanup
        fakeVectorStoreService.failVerify.set(true)

        val docId = uploadPdf(token, pdfBytes, "architecture.pdf")
        assertEquals(DocumentStatus.FAILED, awaitDocumentStatus(docId, DocumentStatus.FAILED))

        // Partial v1 vectors must have been compensated/deleted
        assertEquals(0L, fakeVectorStoreService.countDocumentVectors(docId, userId, 1))

        mockMvc.perform(
            get("/api/v1/documents/$docId/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value("FAILED"))
            .andExpect(jsonPath("$.data.totalChunks").value(0))
            .andExpect(jsonPath("$.data.errorMessage").isNotEmpty)

        // Seed a simulated stale v1 vector (as if cleanup failed while Qdrant was down)
        val staleChunk = DocumentChunk(
            pointId = DocumentChunk.deterministicPointId(docId, 1, 1, 0),
            chunkId = DocumentChunk.buildChunkId(docId, 1, 1, 0),
            documentId = docId,
            userId = userId,
            pageNumber = 1,
            chunkIndex = 0,
            processingVersion = 1,
            content = "stale v1 chunk",
            estimatedTokens = 3
        )
        fakeVectorStoreService.store[staleChunk.pointId] = StoredVectorRecord(staleChunk, FloatArray(1024) { 0.1f })

        // Non-owner retry -> 404
        mockMvc.perform(
            post("/api/v1/documents/$docId/retry")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $otherToken")
        ).andExpect(status().isNotFound)

        // Now recover Qdrant and retry -> 202 with processingVersion = 2
        fakeVectorStoreService.failVerify.set(false)
        mockMvc.perform(
            post("/api/v1/documents/$docId/retry")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isAccepted)
            .andExpect(jsonPath("$.data.documentId").value(docId.toString()))
            .andExpect(jsonPath("$.data.status").value("PROCESSING"))
            .andExpect(jsonPath("$.data.processingVersion").value(2))

        assertEquals(DocumentStatus.READY, awaitDocumentStatus(docId, DocumentStatus.READY))

        // Old v1 stale vector MUST be gone; only v2 vectors exist (no duplicates!)
        assertEquals(0L, fakeVectorStoreService.countDocumentVectors(docId, userId, 1))
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(docId, userId, 2))
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(docId, userId, null))

        // Retrying a READY document -> 409 Conflict
        mockMvc.perform(
            post("/api/v1/documents/$docId/retry")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DOC_409_RETRY"))
    }

    @Test
    fun `concurrent process requests on UPLOADED document should allow strictly one 202 and reject the other with 409`() {
        val (userId, token) = registerAndLogin("race-process@studymind.dev")
        val pdfBytes = createTextPdf(listOf("Concurrency safety test document for StudyMind backend."))

        // Fail initial auto-processing via embedding error? Better: upload, then reset to UPLOADED cleanly to test /process race
        val docId = uploadPdf(token, pdfBytes, "race.pdf")
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(docId, DocumentStatus.READY))

        // Reset doc back to UPLOADED and add small delay so first worker stays PROCESSING during race
        val entity = documentRepository.findById(docId).orElseThrow()
        entity.status = DocumentStatus.UPLOADED
        entity.totalChunks = 0
        entity.processedAt = null
        documentRepository.saveAndFlush(entity)
        fakeVectorStoreService.deleteDocumentVectors(docId, userId)
        fakeEmbeddingService.delayMs.set(300)

        val latch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val tasks = listOf(
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/documents/$docId/process")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                ).andReturn().response.status
            },
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/documents/$docId/process")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                ).andReturn().response.status
            }
        )

        val futures = tasks.map { pool.submit(it) }
        latch.countDown()
        val statuses = futures.map { it.get(10, TimeUnit.SECONDS) }.sorted()
        pool.shutdown()

        assertEquals(listOf(202, 409), statuses, "Exactly one concurrent /process must succeed (202) and the other fail (409)")
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(docId, DocumentStatus.READY))
    }

    @Test
    fun `stale worker from older processingVersion must not overwrite newer version state or vectors`() {
        val (userId, token) = registerAndLogin("stale-worker@studymind.dev")
        val pdfBytes = createTextPdf(listOf("Stale worker version isolation test content."))

        val docId = uploadPdf(token, pdfBytes, "stale.pdf")
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(docId, DocumentStatus.READY))
        val filePath = documentRepository.findById(docId).orElseThrow().filePath

        // Advance DB document to READY at version 2
        val entity = documentRepository.findById(docId).orElseThrow()
        entity.processingVersion = 2
        documentRepository.saveAndFlush(entity)

        // Simulate a stale worker executing a delayed v1 job
        val staleJob = ClaimedProcessingJob(
            documentId = docId,
            userId = userId,
            filePath = filePath,
            processingVersion = 1,
            previousVersion = 1,
            previousStatus = DocumentStatus.UPLOADED,
            previousErrorMessage = null,
            isRetry = false
        )
        processingWorker.executeJob(staleJob)

        val refreshed = documentRepository.findById(docId).orElseThrow()
        assertEquals(DocumentStatus.READY, refreshed.status)
        assertEquals(2, refreshed.processingVersion)
    }

    @Test
    fun `delete should isolate user vectors, remove FAILED leftover vectors, and compensate DB rollback after vector delete`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-del-vec@studymind.dev")
        val (bobId, bobToken) = registerAndLogin("bob-del-vec@studymind.dev")

        val pdfBytes = createTextPdf(listOf("Important lecture material about distributed systems and consensus."))
        val aliceDoc1 = uploadPdf(aliceToken, pdfBytes, "alice-1.pdf")
        val aliceDoc2 = uploadPdf(aliceToken, pdfBytes, "alice-2.pdf")
        val bobDoc = uploadPdf(bobToken, pdfBytes, "bob-1.pdf")

        assertEquals(DocumentStatus.READY, awaitDocumentStatus(aliceDoc1, DocumentStatus.READY))
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(aliceDoc2, DocumentStatus.READY))
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(bobDoc, DocumentStatus.READY))

        // 1. Delete aliceDoc1 -> removes ONLY aliceDoc1 vectors; aliceDoc2 and bobDoc untouched
        mockMvc.perform(
            delete("/api/v1/documents/$aliceDoc1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        assertEquals(0L, fakeVectorStoreService.countDocumentVectors(aliceDoc1, aliceId, null))
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(aliceDoc2, aliceId, null))
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(bobDoc, bobId, null))

        // 2. Delete FAILED document with leftover vectors (totalChunks == 0) -> vectors STILL cleaned!
        val failedDoc = documentRepository.findById(aliceDoc2).orElseThrow()
        failedDoc.status = DocumentStatus.FAILED
        failedDoc.totalChunks = 0
        failedDoc.processedAt = null
        documentRepository.saveAndFlush(failedDoc)

        mockMvc.perform(
            delete("/api/v1/documents/$aliceDoc2")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)
        assertEquals(0L, fakeVectorStoreService.countDocumentVectors(aliceDoc2, aliceId, null))
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(bobDoc, bobId, null))

        // 3. Delete rollback compensation: if Qdrant delete succeeds and PostgreSQL rolls back,
        //    PDF is restored on disk AND document is compensated to FAILED (never falsely left READY!)
        val bobFilePath = documentRepository.findById(bobDoc).orElseThrow().filePath
        val txTemplate = TransactionTemplate(transactionManager)
        txTemplate.executeWithoutResult { txStatus ->
            documentService.deleteDocument(bobId, bobDoc)
            txStatus.setRollbackOnly()
        }

        assertEquals(0L, fakeVectorStoreService.countDocumentVectors(bobDoc, bobId, null))
        assertTrue(fileStorageService.exists(bobFilePath), "PDF file must be preserved when DB delete rolls back")
        val compensatedDoc = documentRepository.findById(bobDoc).orElseThrow()
        assertEquals(DocumentStatus.FAILED, compensatedDoc.status, "Document must be marked FAILED when vectors were deleted before DB rollback")
        assertEquals(0, compensatedDoc.totalChunks)
        assertNull(compensatedDoc.processedAt)
        assertNotNull(compensatedDoc.errorMessage)
    }

    @Test
    fun `startup recovery should clean up interrupted PROCESSING jobs to FAILED and dispatch pending UPLOADED docs`() {
        val (userId, token) = registerAndLogin("recovery@studymind.dev")
        val pdfBytes = createTextPdf(listOf("Recovery test PDF content for interrupted server restart simulation."))

        val stuckDocId = uploadPdf(token, pdfBytes, "stuck.pdf")
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(stuckDocId, DocumentStatus.READY))

        // Simulate server crash while stuckDocId was in PROCESSING with partial vectors in Qdrant
        val stuckEntity = documentRepository.findById(stuckDocId).orElseThrow()
        stuckEntity.status = DocumentStatus.PROCESSING
        stuckEntity.totalChunks = 0
        stuckEntity.processedAt = null
        documentRepository.saveAndFlush(stuckEntity)
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(stuckDocId, userId, 1))

        // Also simulate an UPLOADED doc that never got dispatched before crash
        val pendingDocId = uploadPdf(token, pdfBytes, "pending.pdf")
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(pendingDocId, DocumentStatus.READY))
        val pendingEntity = documentRepository.findById(pendingDocId).orElseThrow()
        pendingEntity.status = DocumentStatus.UPLOADED
        pendingEntity.totalChunks = 0
        pendingEntity.processedAt = null
        documentRepository.saveAndFlush(pendingEntity)
        fakeVectorStoreService.deleteDocumentVectors(pendingDocId, userId)

        // Execute recovery
        val recoveredProcessing = recoveryService.recoverInterruptedProcessingJobs()
        val dispatchedUploads = recoveryService.dispatchPendingUploadedDocuments()

        assertEquals(1, recoveredProcessing)
        assertEquals(1, dispatchedUploads)

        // Stuck PROCESSING doc -> FAILED with partial vectors cleaned
        val recoveredDoc = documentRepository.findById(stuckDocId).orElseThrow()
        assertEquals(DocumentStatus.FAILED, recoveredDoc.status)
        assertTrue(recoveredDoc.errorMessage!!.contains("restart", ignoreCase = true))
        assertEquals(0L, fakeVectorStoreService.countDocumentVectors(stuckDocId, userId, 1))

        // Pending UPLOADED doc -> processed to READY
        assertEquals(DocumentStatus.READY, awaitDocumentStatus(pendingDocId, DocumentStatus.READY))
        assertEquals(1L, fakeVectorStoreService.countDocumentVectors(pendingDocId, userId, 1))
    }
}
