package com.studymind.backend.document

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.service.DocumentService
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.storage.service.FileStorageService
import com.studymind.backend.user.repository.UserRepository
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.reset
import org.mockito.Mockito.verify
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
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.ObjectMapper
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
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
        "app.storage.max-file-size-bytes=524288",
        "app.document.processing.auto-process-on-upload=false",
        "app.document.processing.recovery-enabled=false",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class DocumentManagementIntegrationTest {

    companion object {
        @TempDir
        @JvmStatic
        lateinit var tempUploadDir: Path

        @DynamicPropertySource
        @JvmStatic
        fun registerStorageProperties(registry: DynamicPropertyRegistry) {
            registry.add("app.storage.upload-dir") { tempUploadDir.toAbsolutePath().toString() }
        }
    }

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired
    private lateinit var documentRepository: DocumentRepository

    @Autowired
    private lateinit var chatSessionRepository: ChatSessionRepository

    @Autowired
    private lateinit var chatMessageRepository: ChatMessageRepository

    @Autowired
    private lateinit var messageSourceRepository: MessageSourceRepository

    @Autowired
    private lateinit var fileStorageService: FileStorageService

    @Autowired
    private lateinit var documentService: DocumentService

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @MockitoBean
    private lateinit var vectorStoreService: VectorStoreService

    @BeforeEach
    @AfterEach
    fun cleanState() {
        reset(vectorStoreService)
        messageSourceRepository.deleteAll()
        chatMessageRepository.deleteAll()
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

    private fun createValidPdfBytes(pageCount: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            repeat(pageCount) {
                doc.addPage(PDPage())
            }
            doc.save(out)
        }
        return out.toByteArray()
    }

    private fun registerAndLogin(email: String, fullName: String = "Study User"): Pair<UUID, String> {
        val registerResult = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "fullName" to fullName,
                            "email" to email,
                            "password" to "StrongPass@123"
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andReturn()

        val userId = UUID.fromString(
            objectMapper.readTree(registerResult.response.contentAsString)
                .get("data").get("id").asString()
        )

        val loginResult = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("email" to email, "password" to "StrongPass@123")
                    )
                )
        )
            .andExpect(status().isOk)
            .andReturn()

        val accessToken = objectMapper.readTree(loginResult.response.contentAsString)
            .get("data").get("accessToken").asString()

        return userId to accessToken
    }

    private fun uploadPdfViaApi(
        token: String,
        fileName: String = "lecture-01.pdf",
        title: String? = null,
        pdfBytes: ByteArray = createValidPdfBytes()
    ): UUID {
        val filePart = MockMultipartFile("file", fileName, "application/pdf", pdfBytes)
        val builder = multipart("/api/v1/documents")
            .file(filePart)
            .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        if (title != null) {
            builder.param("title", title)
        }

        val result = mockMvc.perform(builder)
            .andExpect(status().isCreated)
            .andReturn()

        return UUID.fromString(
            objectMapper.readTree(result.response.contentAsString)
                .get("data").get("id").asString()
        )
    }

    @Test
    fun `upload should succeed with valid PDF, derive default title, sanitize filename, and hide internal filePath`() {
        val (_, token) = registerAndLogin("upload-ok@studymind.dev")
        val pdfBytes = createValidPdfBytes(pageCount = 2)
        val filePart = MockMultipartFile(
            "file",
            "../../tài liệu học tập 01.pdf",
            "application/pdf",
            pdfBytes
        )

        val result = mockMvc.perform(
            multipart("/api/v1/documents")
                .file(filePart)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isCreated)
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").isNotEmpty)
            .andExpect(jsonPath("$.data.title").value("tài liệu học tập 01"))
            .andExpect(jsonPath("$.data.fileName").value("tài liệu học tập 01.pdf"))
            .andExpect(jsonPath("$.data.fileSize").value(pdfBytes.size))
            .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.totalChunks").value(0))
            .andExpect(jsonPath("$.data.processingVersion").value(1))
            .andExpect(jsonPath("$.data.status").value("UPLOADED"))
            .andExpect(jsonPath("$.data.filePath").doesNotExist())
            .andReturn()

        val documentId = UUID.fromString(
            objectMapper.readTree(result.response.contentAsString).get("data").get("id").asString()
        )
        assertTrue(result.response.getHeader(HttpHeaders.LOCATION)!!.endsWith("/api/v1/documents/$documentId"))

        val storedEntity = documentRepository.findById(documentId).orElseThrow()
        assertFalse(storedEntity.filePath.contains(".."))
        assertTrue(fileStorageService.exists(storedEntity.filePath))
    }

    @Test
    fun `upload should reject missing file, empty file, non-PDF, spoofed PDF, oversized file, and invalid title`() {
        val (_, token) = registerAndLogin("upload-errors@studymind.dev")

        // 1. Missing file part -> 400
        mockMvc.perform(
            multipart("/api/v1/documents")
                .param("title", "No File")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_PARAM"))

        // 2. Empty file -> 400
        mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "empty.pdf", "application/pdf", ByteArray(0)))
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("STORAGE_400_EMPTY_FILE"))

        // 3. Non-PDF file (.txt) -> 415
        mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "notes.txt", "text/plain", "hello".toByteArray()))
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isUnsupportedMediaType)
            .andExpect(jsonPath("$.code").value("STORAGE_415_FILE_TYPE"))

        // 4. Spoofed PDF (.pdf + %PDF- header + garbage payload) -> 400 INVALID_PDF_FILE
        mockMvc.perform(
            multipart("/api/v1/documents")
                .file(
                    MockMultipartFile(
                        "file",
                        "spoof.pdf",
                        "application/pdf",
                        "%PDF-1.7\nnot-a-real-pdf-structure".toByteArray()
                    )
                )
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("STORAGE_400_INVALID_PDF"))

        // 5. Oversized file (> 512KB test limit) -> 413
        val oversized = ByteArray(600 * 1024) { 'A'.code.toByte() }
        mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "huge.pdf", "application/pdf", oversized))
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isContentTooLarge)
            .andExpect(jsonPath("$.code").value("STORAGE_413_FILE_TOO_LARGE"))

        // 6. Title exceeding 255 characters -> 400
        mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "valid.pdf", "application/pdf", createValidPdfBytes()))
                .param("title", "a".repeat(256))
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Verify zero orphan files remain in temp upload dir after all rejected uploads
        val remainingFiles = Files.walk(tempUploadDir)
            .filter { Files.isRegularFile(it) }
            .count()
        assertEquals(0L, remainingFiles)
    }

    @Test
    fun `upload should rollback and remove physical file from storage if DB persistence fails`() {
        // Use a random non-existent userId to trigger FK violation on saveAndFlush
        val nonExistentUserId = UUID.randomUUID()
        val filePart = MockMultipartFile("file", "rollback-test.pdf", "application/pdf", createValidPdfBytes())

        assertThrows<Exception> {
            documentService.uploadDocument(nonExistentUserId, filePart, "Will Fail FK")
        }

        val remainingFiles = Files.walk(tempUploadDir)
            .filter { Files.isRegularFile(it) }
            .count()
        assertEquals(0L, remainingFiles, "Orphaned PDF file must be cleaned up when DB transaction rolls back")
    }

    @Test
    fun `list should enforce ownership isolation, search with wildcard escaping, filter by status, paginate, and sort`() {
        val (_, aliceToken) = registerAndLogin("alice-list@studymind.dev", "Alice")
        val (_, bobToken) = registerAndLogin("bob-list@studymind.dev", "Bob")

        val docAId = uploadPdfViaApi(aliceToken, "calculus_100%_intro.pdf", "Alpha Calculus 100%_Guide")
        val docBId = uploadPdfViaApi(aliceToken, "beta-physics.pdf", "Beta Physics Notes", createValidPdfBytes(3))
        val docCId = uploadPdfViaApi(aliceToken, "gamma-chem.pdf", "Gamma Chemistry")
        uploadPdfViaApi(bobToken, "bob-secret.pdf", "Bob Private Calculus")

        // Mark docB as FAILED to test status filtering
        val docB = documentRepository.findById(docBId).orElseThrow()
        docB.status = DocumentStatus.FAILED
        docB.errorMessage = "Simulated parse timeout"
        documentRepository.saveAndFlush(docB)

        // 1. Alice sees only her 3 documents (Bob's is isolated)
        mockMvc.perform(
            get("/api/v1/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.totalElements").value(3))
            .andExpect(jsonPath("$.data.page").value(0))
            .andExpect(jsonPath("$.data.size").value(20))

        // 2. Search with literal % and _ characters (must be escaped, not treated as SQL wildcards)
        mockMvc.perform(
            get("/api/v1/documents")
                .param("keyword", "100%_")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(docAId.toString()))

        // 3. Combined filter: status=FAILED + keyword=physics + sort=title,asc + page=0 + size=1
        mockMvc.perform(
            get("/api/v1/documents")
                .param("status", "FAILED")
                .param("keyword", "PHYSICS")
                .param("sort", "title,asc")
                .param("page", "0")
                .param("size", "1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.totalPages").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(docBId.toString()))
            .andExpect(jsonPath("$.data.content[0].status").value("FAILED"))

        // 4. Sort by title ascending with pagination (page 0 size 2 -> Alpha, Beta; page 1 size 2 -> Gamma)
        mockMvc.perform(
            get("/api/v1/documents")
                .param("sort", "title,asc")
                .param("page", "0")
                .param("size", "2")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(2))
            .andExpect(jsonPath("$.data.content[0].id").value(docAId.toString()))
            .andExpect(jsonPath("$.data.content[1].id").value(docBId.toString()))
            .andExpect(jsonPath("$.data.first").value(true))
            .andExpect(jsonPath("$.data.last").value(false))

        mockMvc.perform(
            get("/api/v1/documents")
                .param("sort", "title,asc")
                .param("page", "1")
                .param("size", "2")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(docCId.toString()))
            .andExpect(jsonPath("$.data.last").value(true))

        // 5. Invalid pagination, sort, and status -> 400
        mockMvc.perform(
            get("/api/v1/documents")
                .param("page", "-1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_PAGINATION"))

        mockMvc.perform(
            get("/api/v1/documents")
                .param("size", "101")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_PAGINATION"))

        mockMvc.perform(
            get("/api/v1/documents")
                .param("sort", "filePath,asc")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_SORT"))

        mockMvc.perform(
            get("/api/v1/documents")
                .param("status", "UNKNOWN_STATE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("DOC_400_STATUS"))
    }

    @Test
    fun `detail and patch update should enforce ownership, PATCH semantics, and ignore immutable fields`() {
        val (_, aliceToken) = registerAndLogin("alice-detail@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-detail@studymind.dev")

        val docId = uploadPdfViaApi(aliceToken, "original.pdf", "Initial Title")

        // Owner detail -> 200
        mockMvc.perform(
            get("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.id").value(docId.toString()))
            .andExpect(jsonPath("$.data.title").value("Initial Title"))
            .andExpect(jsonPath("$.data.filePath").doesNotExist())

        // Non-owner detail -> 404
        mockMvc.perform(
            get("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404"))

        // Unknown UUID -> 404
        mockMvc.perform(
            get("/api/v1/documents/${UUID.randomUUID()}")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)

        // Malformed UUID -> 400
        mockMvc.perform(
            get("/api/v1/documents/not-a-uuid")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)

        // PATCH with empty JSON {} preserves title
        mockMvc.perform(
            patch("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("Initial Title"))

        // PATCH updates title and ignores forbidden/unknown fields (mass assignment protection)
        mockMvc.perform(
            patch("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "title" to "  Updated Study Guide  ",
                            "status" to "READY",
                            "filePath" to "/etc/passwd",
                            "totalChunks" to 999
                        )
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("Updated Study Guide"))
            .andExpect(jsonPath("$.data.status").value("UPLOADED"))
            .andExpect(jsonPath("$.data.totalChunks").value(0))

        // PATCH with blank title -> 400
        mockMvc.perform(
            patch("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Non-owner PATCH -> 404
        mockMvc.perform(
            patch("/api/v1/documents/$docId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Hacked"}""")
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `preview and download should stream exact PDF bytes with security headers, range support, and ownership checks`() {
        val (_, aliceToken) = registerAndLogin("alice-stream@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-stream@studymind.dev")

        val pdfBytes = createValidPdfBytes(pageCount = 2)
        val docId = uploadPdfViaApi(aliceToken, "Giáo trình Toán.pdf", "Toán cao cấp", pdfBytes)

        // 1. Preview full stream (inline)
        val previewResult = mockMvc.perform(
            get("/api/v1/documents/$docId/preview")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, pdfBytes.size.toString()))
            .andReturn()

        val previewDisposition = previewResult.response.getHeader(HttpHeaders.CONTENT_DISPOSITION)!!
        assertTrue(previewDisposition.startsWith("inline;"), "Expected inline disposition, got: $previewDisposition")
        assertTrue(previewDisposition.contains("filename*=UTF-8''"))
        assertTrue(previewResult.response.getHeader(HttpHeaders.CACHE_CONTROL)!!.contains("private"))
        assertArrayEquals(pdfBytes, previewResult.response.contentAsByteArray)

        // 2. Preview HTTP Range request (206 Partial Content)
        val rangeResult = mockMvc.perform(
            get("/api/v1/documents/$docId/preview")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .header(HttpHeaders.RANGE, "bytes=0-15")
        )
            .andExpect(status().isPartialContent)
            .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
            .andReturn()

        assertArrayEquals(pdfBytes.copyOfRange(0, 16), rangeResult.response.contentAsByteArray)

        // 3. Preview invalid Range -> 416
        mockMvc.perform(
            get("/api/v1/documents/$docId/preview")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .header(HttpHeaders.RANGE, "bytes=${pdfBytes.size + 10}-${pdfBytes.size + 20}")
        )
            .andExpect(status().isRequestedRangeNotSatisfiable)

        // 4. Download (attachment + Unicode UTF-8 header + exact bytes)
        val downloadResult = mockMvc.perform(
            get("/api/v1/documents/$docId/download")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, pdfBytes.size.toString()))
            .andReturn()

        val downloadDisposition = downloadResult.response.getHeader(HttpHeaders.CONTENT_DISPOSITION)!!
        assertTrue(downloadDisposition.startsWith("attachment;"), "Expected attachment disposition, got: $downloadDisposition")
        assertTrue(downloadDisposition.contains("filename*=UTF-8''"))
        assertArrayEquals(pdfBytes, downloadResult.response.contentAsByteArray)

        // 5. Non-owner preview & download -> 404
        mockMvc.perform(
            get("/api/v1/documents/$docId/preview")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)

        mockMvc.perform(
            get("/api/v1/documents/$docId/download")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)

        // 6. Missing physical file on disk -> 404 STORAGE_404
        val entity = documentRepository.findById(docId).orElseThrow()
        assertTrue(fileStorageService.delete(entity.filePath))

        mockMvc.perform(
            get("/api/v1/documents/$docId/preview")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("STORAGE_404"))

        mockMvc.perform(
            get("/api/v1/documents/$docId/download")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("STORAGE_404"))
    }

    @Test
    fun `status endpoint should return persisted status read-only and enforce ownership`() {
        val (_, aliceToken) = registerAndLogin("alice-status@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-status@studymind.dev")

        val docId = uploadPdfViaApi(aliceToken, "status-check.pdf", "Status Doc")

        mockMvc.perform(
            get("/api/v1/documents/$docId/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.documentId").value(docId.toString()))
            .andExpect(jsonPath("$.data.status").value("UPLOADED"))
            .andExpect(jsonPath("$.data.totalPages").value(1))
            .andExpect(jsonPath("$.data.totalChunks").value(0))
            .andExpect(jsonPath("$.data.processingVersion").value(1))
            .andExpect(jsonPath("$.data.errorMessage").doesNotExist())
            .andExpect(jsonPath("$.data.updatedAt").isNotEmpty)

        // Non-owner -> 404
        mockMvc.perform(
            get("/api/v1/documents/$docId/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)
    }

    @Test
    fun `delete should purge owned file and DB record, preserve chat citation snapshot, block 409 states, and restore file on rollback`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-delete@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-delete@studymind.dev")

        // 1. Delete UPLOADED document with a linked MessageSource -> 204, file purged, MessageSource preserved with document_id = NULL
        val deletableDocId = uploadPdfViaApi(aliceToken, "delete-me.pdf", "Deletable Doc")
        val deletableEntity = documentRepository.findById(deletableDocId).orElseThrow()
        val deletableFilePath = deletableEntity.filePath

        val user = userRepository.findById(aliceId).orElseThrow()
        val session = chatSessionRepository.saveAndFlush(ChatSession(user = user, title = "Study Chat"))
        val assistantMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = "Answer citing page 1",
                messageOrder = 1,
                modelName = "openai/gpt-4o-mini"
            )
        )
        val source = messageSourceRepository.saveAndFlush(
            MessageSource(
                message = assistantMsg,
                document = deletableEntity,
                qdrantPointId = UUID.randomUUID(),
                documentName = "Deletable Doc",
                pageNumber = 1,
                excerpt = "Key theorem excerpt",
                relevanceScore = 0.92,
                processingVersion = 1,
                sourceOrder = 1
            )
        )

        // Non-owner cannot delete -> 404
        mockMvc.perform(
            delete("/api/v1/documents/$deletableDocId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)

        // Owner deletes -> 204
        mockMvc.perform(
            delete("/api/v1/documents/$deletableDocId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNoContent)

        assertFalse(documentRepository.existsById(deletableDocId))
        assertFalse(fileStorageService.exists(deletableFilePath))

        // Verify chat citation snapshot survived with document == null (ON DELETE SET NULL)
        val persistedSource = messageSourceRepository.findById(source.id!!).orElseThrow()
        assertNull(persistedSource.document)
        assertEquals("Deletable Doc", persistedSource.documentName)
        assertEquals("Key theorem excerpt", persistedSource.excerpt)

        // 2. Delete PROCESSING document -> 409 Conflict, file & DB remain intact
        val processingDocId = uploadPdfViaApi(aliceToken, "processing.pdf", "Processing Doc")
        val processingEntity = documentRepository.findById(processingDocId).orElseThrow()
        processingEntity.status = DocumentStatus.PROCESSING
        documentRepository.saveAndFlush(processingEntity)

        mockMvc.perform(
            delete("/api/v1/documents/$processingDocId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DOC_409_PROCESSING"))
        assertTrue(documentRepository.existsById(processingDocId))
        assertTrue(fileStorageService.exists(processingEntity.filePath))

        // 3. Delete READY (indexed) document -> now cleans Qdrant vectors and returns 204 No Content
        val readyDocId = uploadPdfViaApi(aliceToken, "ready.pdf", "Ready Indexed Doc")
        val readyEntity = documentRepository.findById(readyDocId).orElseThrow()
        val readyFilePath = readyEntity.filePath
        readyEntity.status = DocumentStatus.READY
        readyEntity.totalPages = 1
        readyEntity.totalChunks = 5
        readyEntity.processedAt = Instant.now()
        documentRepository.saveAndFlush(readyEntity)

        // If Qdrant is temporarily unavailable, delete returns 503 and preserves DB + PDF
        doThrow(BusinessException(ErrorCode.VECTOR_DB_ERROR))
            .`when`(vectorStoreService).deleteDocumentVectors(readyDocId, aliceId)

        mockMvc.perform(
            delete("/api/v1/documents/$readyDocId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("VECTOR_503"))
        assertTrue(documentRepository.existsById(readyDocId))
        assertTrue(fileStorageService.exists(readyFilePath))

        // When Qdrant succeeds, READY document is deleted cleanly along with vectors and PDF
        reset(vectorStoreService)
        doNothing().`when`(vectorStoreService).deleteDocumentVectors(readyDocId, aliceId)

        mockMvc.perform(
            delete("/api/v1/documents/$readyDocId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNoContent)
        verify(vectorStoreService).deleteDocumentVectors(readyDocId, aliceId)
        assertFalse(documentRepository.existsById(readyDocId))
        assertFalse(fileStorageService.exists(readyFilePath))

        // 4. Delete document whose physical file is already missing on disk -> still 204 & cleans DB metadata
        val missingFileDocId = uploadPdfViaApi(aliceToken, "missing-disk.pdf", "Missing Disk File")
        val missingFileEntity = documentRepository.findById(missingFileDocId).orElseThrow()
        assertTrue(fileStorageService.delete(missingFileEntity.filePath))

        mockMvc.perform(
            delete("/api/v1/documents/$missingFileDocId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNoContent)
        assertFalse(documentRepository.existsById(missingFileDocId))

        // 5. Rollback safety: if enclosing transaction rolls back after deleteDocument, staged file is restored
        val rollbackDocId = uploadPdfViaApi(aliceToken, "rollback-delete.pdf", "Rollback Delete Doc")
        val rollbackFilePath = documentRepository.findById(rollbackDocId).orElseThrow().filePath

        val txTemplate = TransactionTemplate(transactionManager)
        txTemplate.executeWithoutResult { txStatus ->
            documentService.deleteDocument(aliceId, rollbackDocId)
            txStatus.setRollbackOnly()
        }

        assertTrue(documentRepository.existsById(rollbackDocId), "DB record must remain after rollback")
        assertTrue(fileStorageService.exists(rollbackFilePath), "Staged physical file must be restored after rollback")
        assertNotNull(documentRepository.findById(rollbackDocId).orElse(null))
    }

    @Test
    fun `all document endpoints should require valid Bearer JWT and reject unauthenticated or invalid tokens`() {
        val randomId = UUID.randomUUID()

        val requests = listOf(
            get("/api/v1/documents"),
            get("/api/v1/documents/$randomId"),
            patch("/api/v1/documents/$randomId")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Test"}"""),
            get("/api/v1/documents/$randomId/preview"),
            get("/api/v1/documents/$randomId/download"),
            get("/api/v1/documents/$randomId/status"),
            post("/api/v1/documents/$randomId/process"),
            post("/api/v1/documents/$randomId/retry"),
            delete("/api/v1/documents/$randomId")
        )

        for (req in requests) {
            mockMvc.perform(req)
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("AUTH_401"))
        }

        // Unauthenticated upload -> 401
        mockMvc.perform(
            multipart("/api/v1/documents")
                .file(MockMultipartFile("file", "unauth.pdf", "application/pdf", createValidPdfBytes()))
        )
            .andExpect(status().isUnauthorized)

        // Invalid JWT token -> 401
        mockMvc.perform(
            get("/api/v1/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token")
        )
            .andExpect(status().isUnauthorized)
    }
}
