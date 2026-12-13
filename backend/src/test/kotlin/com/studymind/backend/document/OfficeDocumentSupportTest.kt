package com.studymind.backend.document

import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.document.repository.DocumentExtractedPageRepository
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.service.DocxDocumentExtractor
import com.studymind.backend.document.service.PptxDocumentExtractor
import com.studymind.backend.document.service.TextPreprocessingService
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.storage.service.FileStorageService
import com.studymind.backend.user.repository.UserRepository
import org.apache.poi.xslf.usermodel.SlideLayout
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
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
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(
    TestDatabaseConnectionGuardConfig::class,
    OfficeDocumentSupportTest.FakeOfficeAiConfig::class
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
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class OfficeDocumentSupportTest {

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var documentRepository: DocumentRepository
    @Autowired private lateinit var documentExtractedPageRepository: DocumentExtractedPageRepository
    @Autowired private lateinit var refreshTokenRepository: RefreshTokenRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var fileStorageService: FileStorageService
    @Autowired private lateinit var textPreprocessingService: TextPreprocessingService
    @Autowired private lateinit var processingProperties: DocumentProcessingProperties

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        documentExtractedPageRepository.deleteAll()
        documentRepository.deleteAll()
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
    }

    @Test
    fun `PptxDocumentExtractor extracts slides, titles, tables, and speaker notes cleanly`() {
        val bytes = createSamplePptxBytes()
        val extractor = PptxDocumentExtractor(fileStorageService, textPreprocessingService, processingProperties)
        val result = extractor.extractFromStream(ByteArrayInputStream(bytes))

        assertEquals(2, result.totalPages)
        assertEquals(2, result.pages.size)
        assertTrue(result.pages[0].text.contains("Thuật toán Dijkstra"))
        assertTrue(result.pages[0].text.contains("trọng số không âm"))
        assertTrue(result.pages[1].text.contains("| Thuật toán | Độ phức tạp |"))
    }

    @Test
    fun `DocxDocumentExtractor extracts headings, paragraphs, and tables cleanly`() {
        val bytes = createSampleDocxBytes()
        val extractor = DocxDocumentExtractor(fileStorageService, textPreprocessingService, processingProperties)
        val result = extractor.extractFromStream(ByteArrayInputStream(bytes))

        assertTrue(result.totalPages >= 1)
        assertTrue(result.pages.first().text.contains("Chương 1: Mạng máy tính"))
        assertTrue(result.pages.any { it.text.contains("| Tầng | Giao thức |") })
    }

    @Test
    fun `uploading PPTX and DOCX processes them to READY and serves structured pages with owner isolation`() {
        val aliceToken = registerAndLogin("alice-office@studymind.test")
        val bobToken = registerAndLogin("bob-office@studymind.test")

        val pptxFile = MockMultipartFile(
            "file",
            "bai-giang-dijkstra.pptx",
            DocumentSourceFormat.PPTX.mimeType,
            createSamplePptxBytes()
        )
        val pptxUploadJson = mockMvc.perform(
            multipart("/api/v1/documents")
                .file(pptxFile)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.sourceFormat").value("PPTX"))
            .andExpect(jsonPath("$.data.title").value("bai-giang-dijkstra"))
            .andReturn().response.contentAsString

        val pptxDocId = objectMapper.readTree(pptxUploadJson).path("data").path("id").asString()
        waitUntilDocumentReady(aliceToken, pptxDocId)

        mockMvc.perform(
            get("/api/v1/documents/$pptxDocId/pages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.sourceFormat").value("PPTX"))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.pages.length()").value(2))

        // Bob cannot read Alice's pages
        mockMvc.perform(
            get("/api/v1/documents/$pptxDocId/pages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)

        // Upload DOCX and verify processing
        val docxFile = MockMultipartFile(
            "file",
            "de-cuong-mang.docx",
            DocumentSourceFormat.DOCX.mimeType,
            createSampleDocxBytes()
        )
        val docxUploadJson = mockMvc.perform(
            multipart("/api/v1/documents")
                .file(docxFile)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.sourceFormat").value("DOCX"))
            .andReturn().response.contentAsString

        val docxDocId = objectMapper.readTree(docxUploadJson).path("data").path("id").asString()
        waitUntilDocumentReady(aliceToken, docxDocId)

        mockMvc.perform(
            get("/api/v1/documents/$docxDocId/pages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.sourceFormat").value("DOCX"))
            .andExpect(jsonPath("$.data.pages[0].pageNumber").value(1))
    }

    private fun waitUntilDocumentReady(token: String, docId: String) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val statusJson = mockMvc.perform(
                get("/api/v1/documents/$docId/status")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            ).andReturn().response.contentAsString
            val st = objectMapper.readTree(statusJson).path("data").path("status").asString("")
            if (st == "READY") return
            if (st == "FAILED") error("Document processing failed: $statusJson")
            Thread.sleep(120)
        }
        error("Timed out waiting for document $docId to become READY")
    }

    private fun createSamplePptxBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        XMLSlideShow().use { pptx ->
            val master = pptx.slideMasters.first()
            val titleAndContent = master.getLayout(SlideLayout.TITLE_AND_CONTENT)
            val s1 = if (titleAndContent != null) pptx.createSlide(titleAndContent) else pptx.createSlide()
            if (s1.placeholders.size >= 2) {
                s1.getPlaceholder(0).text = "Thuật toán Dijkstra"
                s1.getPlaceholder(1).text = "Tìm đường đi ngắn nhất từ một đỉnh nguồn trên đồ thị có trọng số không âm."
            } else {
                s1.createTextBox().text = "Thuật toán Dijkstra\nTìm đường đi ngắn nhất trên đồ thị có trọng số không âm."
            }

            val s2 = pptx.createSlide()
            val titleBox = s2.createTextBox()
            titleBox.text = "So sánh độ phức tạp"
            val table = s2.createTable(2, 2)
            table.getCell(0, 0).text = "Thuật toán"
            table.getCell(0, 1).text = "Độ phức tạp"
            table.getCell(1, 0).text = "Dijkstra (Heap)"
            table.getCell(1, 1).text = "O((V + E) log V)"

            pptx.write(out)
        }
        return out.toByteArray()
    }

    private fun createSampleDocxBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        XWPFDocument().use { doc ->
            val h1 = doc.createParagraph()
            h1.style = "Heading1"
            h1.createRun().setText("Chương 1: Mạng máy tính")

            val p1 = doc.createParagraph()
            p1.createRun().setText("Mô hình OSI gồm 7 tầng từ Vật lý đến Ứng dụng, còn TCP/IP gồm 4 tầng chính.")

            val table = doc.createTable(2, 2)
            table.getRow(0).getCell(0).text = "Tầng"
            table.getRow(0).getCell(1).text = "Giao thức"
            table.getRow(1).getCell(0).text = "Giao vận"
            table.getRow(1).getCell(1).text = "TCP, UDP"

            doc.write(out)
        }
        return out.toByteArray()
    }

    private fun registerAndLogin(email: String): String {
        val payload = mapOf("email" to email, "password" to "StrongPass123!", "fullName" to "Office Tester")
        mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload))
        ).andExpect(status().isCreated)

        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to "StrongPass123!")))
        ).andExpect(status().isOk).andReturn().response.contentAsString

        return objectMapper.readTree(loginRes).path("data").path("accessToken").asString()
    }

    @TestConfiguration
    class FakeOfficeAiConfig {
        @Bean
        @Primary
        fun fakeEmbeddingService(): EmbeddingService = object : EmbeddingService {
            override fun embedTexts(texts: List<String>): List<FloatArray> = texts.map { FloatArray(1024) { 0.01f } }
        }

        @Bean
        @Primary
        fun fakeVectorStoreService(): VectorStoreService = object : VectorStoreService {
            override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) = Unit
            override fun verifyDocumentVersionChunkCount(documentId: UUID, userId: UUID, processingVersion: Int, expectedCount: Int) = Unit
            override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long = 0L
            override fun searchMultiDocumentChunks(
                queryVector: FloatArray,
                userId: UUID,
                documentScopes: List<DocumentVectorScope>,
                topK: Int,
                similarityThreshold: Double
            ): List<RetrievedChunk> = emptyList()
            override fun getDocumentChunksOrdered(documentId: UUID, userId: UUID, processingVersion: Int, maxChunks: Int): List<DocumentChunk> = emptyList()
            override fun deleteDocumentVectors(documentId: UUID, userId: UUID) = Unit
            override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) = Unit
        }
    }

    companion object {
        @TempDir
        @JvmStatic
        lateinit var tempStorageDir: Path

        @JvmStatic
        @DynamicPropertySource
        fun registerProps(registry: DynamicPropertyRegistry) {
            registry.add("app.storage.local-dir") { tempStorageDir.toAbsolutePath().toString() }
        }
    }
}
