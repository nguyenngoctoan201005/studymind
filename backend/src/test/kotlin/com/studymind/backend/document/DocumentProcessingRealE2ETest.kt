package com.studymind.backend.document

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.service.DocumentProcessingWorker
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.user.repository.UserRepository
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore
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
 * Full real end-to-end integration test exercising:
 * - Real PostgreSQL (`studymind_test_db` isolated via TestDatabaseUrlGuard)
 * - Real PDFBox text extraction + Vietnamese NFC preprocessing + chunking
 * - Real Ollama `bge-m3` 1024-dim dense embedding
 * - Real Qdrant vector upsert, count verification, Spring AI VectorStore similarity search, and cleanup
 *   using the isolated test collection `embedding_test` (never touches `document_chunks`).
 */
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
        "spring.ai.model.embedding=ollama",
        "spring.ai.vectorstore.qdrant.collection-name=embedding_test",
        "spring.ai.vectorstore.qdrant.content-field-name=doc_content",
        "app.document.processing.auto-process-on-upload=true",
        "app.document.processing.recovery-enabled=false"
    ]
)
class DocumentProcessingRealE2ETest {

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
    @Autowired private lateinit var vectorStoreService: VectorStoreService
    @Autowired private lateinit var vectorStore: VectorStore
    @Autowired private lateinit var processingWorker: DocumentProcessingWorker

    private var createdDocId: UUID? = null
    private var createdUserId: UUID? = null

    @AfterEach
    fun cleanup() {
        val docId = createdDocId
        val userId = createdUserId
        if (docId != null && userId != null) {
            try {
                vectorStoreService.deleteDocumentVectors(docId, userId)
            } catch (_: Exception) {
            }
        }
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

    private fun createRealVietnamesePdf(): ByteArray {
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
                    "Chương 1: Kiến trúc RAG và tìm kiếm ngữ nghĩa.",
                    "Hệ thống StudyMind sử dụng mô hình BGE-M3 để biểu diễn đoạn văn thành vector 1024 chiều."
                ),
                listOf(
                    "Chương 2: Lưu trữ vector trong Qdrant.",
                    "Mỗi đoạn văn bản được gắn metadata gồm document_id, user_id, page_number và processing_version."
                )
            )

            for (lines in pages) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    stream.beginText()
                    stream.setFont(font, 11f)
                    stream.setLeading(15f)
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
    fun `end-to-end real PDF upload, Ollama BGE-M3 embedding, Qdrant indexing, Spring AI search, and full delete cleanup`() {
        // 1. Register & login
        val regRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("fullName" to "E2E Student", "email" to "e2e-rag@studymind.dev", "password" to "StrongPass@123")
                    )
                )
        ).andExpect(status().isCreated).andReturn()
        val userId = UUID.fromString(objectMapper.readTree(regRes.response.contentAsString).get("data").get("id").asString())
        createdUserId = userId

        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to "e2e-rag@studymind.dev", "password" to "StrongPass@123")))
        ).andExpect(status().isOk).andReturn()
        val token = objectMapper.readTree(loginRes.response.contentAsString).get("data").get("accessToken").asString()

        // 2. Upload real Vietnamese 2-page PDF -> 201 Created, auto-triggers real pipeline
        val pdfBytes = createRealVietnamesePdf()
        val uploadRes = mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "tai-lieu-rag.pdf", "application/pdf", pdfBytes))
                .param("title", "Tài liệu RAG thực tế")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.status").value("UPLOADED"))
            .andReturn()

        val docId = UUID.fromString(objectMapper.readTree(uploadRes.response.contentAsString).get("data").get("id").asString())
        createdDocId = docId

        // 3. Wait for real Ollama BGE-M3 + Qdrant pipeline to finish (up to 60s)
        val deadline = System.currentTimeMillis() + 60_000
        var finalStatus = DocumentStatus.UPLOADED
        while (System.currentTimeMillis() < deadline) {
            val doc = documentRepository.findById(docId).orElseThrow()
            finalStatus = doc.status
            if ((finalStatus == DocumentStatus.READY || finalStatus == DocumentStatus.FAILED) && !processingWorker.isJobActive(docId)) {
                break
            }
            Thread.sleep(100)
        }
        assertEquals(DocumentStatus.READY, finalStatus, "Real E2E pipeline should reach READY")

        // 4. Verify status API returns exact counts
        mockMvc.perform(
            get("/api/v1/documents/$docId/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value("READY"))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.totalChunks").value(2))
            .andExpect(jsonPath("$.data.processingVersion").value(1))
            .andExpect(jsonPath("$.data.processedAt").isNotEmpty)

        // 5. Verify exact vector count in Qdrant `embedding_test`
        assertEquals(2L, vectorStoreService.countDocumentVectors(docId, userId, 1))

        // 6. Verify 100% compatibility with Spring AI VectorStore.similaritySearch (used by future RAG!)
        val searchResults = vectorStore.similaritySearch(
            SearchRequest.builder()
                .query("StudyMind dùng mô hình nào để tạo vector 1024 chiều?")
                .topK(2)
                .similarityThreshold(0.0)
                .filterExpression("user_id == '$userId' && document_id == '$docId' && processing_version == 1")
                .build()
        )
        assertEquals(2, searchResults.size)
        val topMatch = searchResults.first()
        assertEquals(docId.toString(), topMatch.metadata["document_id"])
        assertEquals(userId.toString(), topMatch.metadata["user_id"])
        assertEquals(1, (topMatch.metadata["page_number"] as Number).toInt())
        assertTrue(topMatch.text!!.contains("BGE-M3"))

        // 7. Delete READY document -> 204, removes DB record, PDF file, and all Qdrant vectors
        mockMvc.perform(
            delete("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        ).andExpect(status().isNoContent)

        assertFalse(documentRepository.existsById(docId))
        assertEquals(0L, vectorStoreService.countDocumentVectors(docId, userId, null))
    }
}
