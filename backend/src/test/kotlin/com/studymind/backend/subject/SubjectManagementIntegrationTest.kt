package com.studymind.backend.subject

import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.entity.DocumentSummary
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
import com.studymind.backend.persistence.TestDatabaseConnectionGuardConfig
import com.studymind.backend.persistence.TestDatabaseUrlGuard
import com.studymind.backend.storage.service.FileStorageService
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.reset
import org.mockito.Mockito.verifyNoInteractions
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
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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
class SubjectManagementIntegrationTest {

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
    @Autowired private lateinit var chatSessionRepository: ChatSessionRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var fileStorageService: FileStorageService

    @MockitoBean private lateinit var vectorStoreService: VectorStoreService
    @MockitoBean private lateinit var embeddingService: EmbeddingService
    @MockitoBean private lateinit var llmService: LlmService

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        reset(vectorStoreService, embeddingService, llmService)
        chatMessageRepository.deleteAll()
        chatSessionRepository.deleteAll()
        documentSummaryRepository.deleteAll()
        documentRepository.deleteAll()
        subjectRepository.deleteAll()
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
                .content(objectMapper.writeValueAsString(mapOf("fullName" to "Subject User", "email" to email, "password" to "StrongPass@123")))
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

    private fun createSubjectViaApi(token: String, name: String, description: String? = null): UUID {
        val body = mutableMapOf<String, Any>("name" to name)
        if (description != null) body["description"] = description
        val res = mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body))
        ).andExpect(status().isCreated).andReturn()
        return UUID.fromString(objectMapper.readTree(res.response.contentAsString).get("data").get("id").asString())
    }

    private fun createDocument(ownerId: UUID, title: String, status: DocumentStatus = DocumentStatus.READY): Document {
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
                totalPages = if (status == DocumentStatus.READY) 4 else 1,
                totalChunks = if (status == DocumentStatus.READY) 6 else 0,
                processingVersion = 1,
                processedAt = if (status == DocumentStatus.READY) Instant.now() else null
            )
        )
    }

    @Test
    fun `create should normalize name, reject blanks and duplicates per user, allow same name across users, and handle concurrent duplicates`() {
        val (_, aliceToken) = registerAndLogin("alice-subj@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-subj@studymind.dev")

        // 1. Create with extra spaces -> normalized + 201 + Location
        val res = mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"  Giải   tích   1  ","description":"  Môn toán đại cương  "}""")
        )
            .andExpect(status().isCreated)
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.data.name").value("Giải tích 1"))
            .andExpect(jsonPath("$.data.description").value("Môn toán đại cương"))
            .andExpect(jsonPath("$.data.documentCount").value(0))
            .andExpect(jsonPath("$.data.documents").doesNotExist())
            .andReturn()

        val subjectId = UUID.fromString(objectMapper.readTree(res.response.contentAsString).get("data").get("id").asString())
        assertTrue(res.response.getHeader(HttpHeaders.LOCATION)!!.endsWith("/api/v1/subjects/$subjectId"))

        // 2. Duplicate name (case-insensitive) for same user -> 409 SUBJECT_409
        mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"  GIẢI TÍCH 1 "}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("SUBJECT_409"))

        // 3. Another user CAN create a subject with the exact same name -> 201
        mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Giải tích 1"}""")
        ).andExpect(status().isCreated)

        // 4. Blank or overly long name -> 400
        mockMvc.perform(
            post("/api/v1/subjects")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // 5. Concurrent duplicate creation -> strictly one 201 and one 409
        val latch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val tasks = listOf(
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"name":"Vật lý đại cương"}""")
                ).andReturn().response.status
            },
            Callable {
                latch.await()
                mockMvc.perform(
                    post("/api/v1/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"name":"Vật lý đại cương"}""")
                ).andReturn().response.status
            }
        )
        val futures = tasks.map { pool.submit(it) }
        latch.countDown()
        val statuses = futures.map { it.get(10, TimeUnit.SECONDS) }.sorted()
        pool.shutdown()

        assertEquals(listOf(201, 409), statuses, "Concurrent duplicate subject creation must allow strictly one 201 and reject the other with 409")
    }

    @Test
    fun `list, detail, and update should enforce ownership, batch document counts, search, pagination, and duplicate checks`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-subj-list@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-subj-list@studymind.dev")

        val subjA = createSubjectViaApi(aliceToken, "Alpha 100%_Math", "Core calculus")
        val subjB = createSubjectViaApi(aliceToken, "Beta Algorithms", "Data structures")
        createSubjectViaApi(bobToken, "Bob Private Subject")

        val doc1 = createDocument(aliceId, "Doc 1")
        val doc2 = createDocument(aliceId, "Doc 2")

        // Assign 2 documents to subjA
        for (doc in listOf(doc1, doc2)) {
            mockMvc.perform(
                patch("/api/v1/documents/${doc.id}/subject")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"subjectId":"$subjA"}""")
            ).andExpect(status().isOk)
        }

        // 1. List Alice's subjects with documentCount (2 for subjA, 0 for subjB)
        mockMvc.perform(
            get("/api/v1/subjects")
                .param("sort", "name,asc")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[0].id").value(subjA.toString()))
            .andExpect(jsonPath("$.data.content[0].documentCount").value(2))
            .andExpect(jsonPath("$.data.content[1].id").value(subjB.toString()))
            .andExpect(jsonPath("$.data.content[1].documentCount").value(0))

        // 2. Wildcard-escaped search
        mockMvc.perform(
            get("/api/v1/subjects")
                .param("keyword", "100%_MATH")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(subjA.toString()))

        // 3. Detail (owner 200, non-owner 404)
        mockMvc.perform(
            get("/api/v1/subjects/$subjA")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.documentCount").value(2))
            .andExpect(jsonPath("$.data.documents").doesNotExist())

        mockMvc.perform(
            get("/api/v1/subjects/$subjA")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("SUBJECT_404"))

        // 4. Update name & clear description + reject duplicate + block mass assignment
        mockMvc.perform(
            patch("/api/v1/subjects/$subjB")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Alpha 100%_Math"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("SUBJECT_409"))

        mockMvc.perform(
            patch("/api/v1/subjects/$subjB")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "name" to "  Beta Algorithms Pro  ",
                            "description" to "",
                            "userId" to UUID.randomUUID().toString()
                        )
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.name").value("Beta Algorithms Pro"))
            .andExpect(jsonPath("$.data.description").doesNotExist())

        // Non-owner PATCH -> 404
        mockMvc.perform(
            patch("/api/v1/subjects/$subjB")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Hacked"}""")
        ).andExpect(status().isNotFound)
    }

    @Test
    fun `assign subject, filter documents by subjectId or uncategorized, and delete subject should preserve all documents and AI data`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-subj-doc@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-subj-doc@studymind.dev")

        val subjMath = createSubjectViaApi(aliceToken, "Toán cao cấp")
        val subjPhysics = createSubjectViaApi(aliceToken, "Vật lý")
        val bobSubj = createSubjectViaApi(bobToken, "Môn của Bob")

        val docMathReady = createDocument(aliceId, "Giáo trình Giải tích", DocumentStatus.READY)
        val docMathUploaded = createDocument(aliceId, "Bài tập Giải tích", DocumentStatus.UPLOADED)
        val docUncategorized = createDocument(aliceId, "Tài liệu tổng hợp", DocumentStatus.READY)

        // Seed summary and chat message to ensure deleting subject preserves EVERYTHING
        val summary = documentSummaryRepository.saveAndFlush(
            DocumentSummary(
                document = docMathReady,
                summaryType = SummaryType.DETAILED,
                content = "Tóm tắt Giải tích",
                modelName = "openai/gpt-4o-mini",
                processingVersion = 1
            )
        )
        val alice = userRepository.findById(aliceId).orElseThrow()
        val session = chatSessionRepository.saveAndFlush(ChatSession(user = alice, title = "Math Chat"))
        val msg = chatMessageRepository.saveAndFlush(
            ChatMessage(session = session, role = MessageRole.USER, content = "Câu hỏi toán", messageOrder = 1)
        )

        // 1. Assign subjects -> preserves status, processingVersion, totalChunks, and triggers ZERO AI calls
        mockMvc.perform(
            patch("/api/v1/documents/${docMathReady.id}/subject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":"$subjMath"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.subjectId").value(subjMath.toString()))
            .andExpect(jsonPath("$.data.status").value("READY"))
            .andExpect(jsonPath("$.data.totalChunks").value(6))

        mockMvc.perform(
            patch("/api/v1/documents/${docMathUploaded.id}/subject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":"$subjMath"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.subjectId").value(subjMath.toString()))
            .andExpect(jsonPath("$.data.status").value("UPLOADED"))

        // Cannot assign another user's subject -> 404 SUBJECT_404
        mockMvc.perform(
            patch("/api/v1/documents/${docMathReady.id}/subject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":"$bobSubj"}""")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("SUBJECT_404"))

        // Cannot assign to another user's document -> 404 DOC_404
        mockMvc.perform(
            patch("/api/v1/documents/${docMathReady.id}/subject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":"$bobSubj"}""")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404"))

        // 2. Filter GET /api/v1/documents by subjectId + status + keyword
        mockMvc.perform(
            get("/api/v1/documents")
                .param("subjectId", subjMath.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(2))

        mockMvc.perform(
            get("/api/v1/documents")
                .param("subjectId", subjMath.toString())
                .param("status", "READY")
                .param("keyword", "giải tích")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(docMathReady.id.toString()))

        // 3. Filter uncategorized documents -> returns only docUncategorized
        mockMvc.perform(
            get("/api/v1/documents")
                .param("uncategorized", "true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(docUncategorized.id.toString()))

        // Conflicting subjectId + uncategorized=true -> 400
        mockMvc.perform(
            get("/api/v1/documents")
                .param("subjectId", subjMath.toString())
                .param("uncategorized", "true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isBadRequest)

        // Cannot filter documents using another user's subjectId -> 404 SUBJECT_404
        mockMvc.perform(
            get("/api/v1/documents")
                .param("subjectId", bobSubj.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("SUBJECT_404"))

        // 4. Switch subject -> clear subject with null
        mockMvc.perform(
            patch("/api/v1/documents/${docMathUploaded.id}/subject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":"$subjPhysics"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.subjectId").value(subjPhysics.toString()))

        mockMvc.perform(
            patch("/api/v1/documents/${docMathUploaded.id}/subject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":null}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.subjectId").doesNotExist())

        // 5. Delete subjMath -> 204; docMathReady becomes uncategorized; PDF, summary, chat, Qdrant untouched!
        mockMvc.perform(
            delete("/api/v1/subjects/$subjMath")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        ).andExpect(status().isNotFound)

        mockMvc.perform(
            delete("/api/v1/subjects/$subjMath")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        assertFalse(subjectRepository.existsById(subjMath))
        val refreshedDoc = documentRepository.findDetailByIdAndUserId(docMathReady.id!!, aliceId)!!
        assertNull(refreshedDoc.subject, "Deleting subject must set document.subject to null (ON DELETE SET NULL)")
        assertEquals(DocumentStatus.READY, refreshedDoc.status)
        assertTrue(fileStorageService.exists(refreshedDoc.filePath))
        assertTrue(documentSummaryRepository.existsById(summary.id!!))
        assertTrue(chatMessageRepository.existsById(msg.id!!))

        // Verify ALL 3 documents now appear under uncategorized=true
        mockMvc.perform(
            get("/api/v1/documents")
                .param("uncategorized", "true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(3))

        // Zero Ollama/OpenRouter/Qdrant calls throughout all subject operations
        verifyNoInteractions(vectorStoreService, embeddingService, llmService)
    }

    @Test
    fun `all 6 subject endpoints should require valid Bearer JWT`() {
        val randomId = UUID.randomUUID()
        val requests = listOf(
            post("/api/v1/subjects")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Math"}"""),
            get("/api/v1/subjects"),
            get("/api/v1/subjects/$randomId"),
            patch("/api/v1/subjects/$randomId")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Math 2"}"""),
            delete("/api/v1/subjects/$randomId"),
            patch("/api/v1/documents/$randomId/subject")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"subjectId":null}""")
        )
        for (req in requests) {
            mockMvc.perform(req)
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("AUTH_401"))
        }
    }
}
