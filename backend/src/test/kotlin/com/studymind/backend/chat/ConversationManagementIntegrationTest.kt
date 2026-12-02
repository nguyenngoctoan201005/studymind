package com.studymind.backend.chat

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.chat.enums.MessageRole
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
class ConversationManagementIntegrationTest {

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

    @MockitoBean
    private lateinit var vectorStoreService: VectorStoreService

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        reset(vectorStoreService)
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

    private fun registerAndLogin(email: String, fullName: String = "Study User"): Pair<UUID, String> {
        val regRes = mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("fullName" to fullName, "email" to email, "password" to "StrongPass@123")))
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

    private fun createDocumentInDb(
        ownerId: UUID,
        title: String,
        status: DocumentStatus = DocumentStatus.READY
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

        val doc = Document(
            user = user,
            title = title,
            fileName = "${title.lowercase().replace(" ", "-")}.pdf",
            filePath = stored.relativePath,
            fileSize = stored.fileSize,
            contentType = stored.contentType,
            status = status,
            totalPages = if (status == DocumentStatus.READY) 3 else 1,
            totalChunks = if (status == DocumentStatus.READY) 8 else 0,
            processingVersion = 1,
            processedAt = if (status == DocumentStatus.READY) Instant.now() else null,
            errorMessage = if (status == DocumentStatus.FAILED) "Sample processing error" else null
        )
        return documentRepository.saveAndFlush(doc)
    }

    private fun createConversationViaApi(
        token: String,
        documentId: UUID,
        title: String? = null
    ): UUID {
        val body = mutableMapOf<String, Any>("documentId" to documentId.toString())
        if (title != null) body["title"] = title

        val res = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body))
        ).andExpect(status().isCreated).andReturn()

        return UUID.fromString(objectMapper.readTree(res.response.contentAsString).get("data").get("id").asString())
    }

    @Test
    fun `create should succeed for owned READY doc with custom or default title and reject non-READY, missing, or non-owned docs`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-conv-create@studymind.dev", "Alice")
        val (bobId, bobToken) = registerAndLogin("bob-conv-create@studymind.dev", "Bob")

        val readyDoc = createDocumentInDb(aliceId, "Giáo trình Giải tích 1", DocumentStatus.READY)
        val uploadedDoc = createDocumentInDb(aliceId, "Uploaded Only", DocumentStatus.UPLOADED)
        val processingDoc = createDocumentInDb(aliceId, "Processing Doc", DocumentStatus.PROCESSING)
        val failedDoc = createDocumentInDb(aliceId, "Failed Doc", DocumentStatus.FAILED)
        val bobReadyDoc = createDocumentInDb(bobId, "Bob Secret Notes", DocumentStatus.READY)

        // 1. Custom title -> 201 Created + Location + linked document summary (no filePath, no messages)
        val customRes = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("documentId" to readyDoc.id.toString(), "title" to "  Ôn tập Chương 1  ")
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").isNotEmpty)
            .andExpect(jsonPath("$.data.title").value("Ôn tập Chương 1"))
            .andExpect(jsonPath("$.data.documentId").value(readyDoc.id.toString()))
            .andExpect(jsonPath("$.data.document.id").value(readyDoc.id.toString()))
            .andExpect(jsonPath("$.data.document.title").value("Giáo trình Giải tích 1"))
            .andExpect(jsonPath("$.data.document.status").value("READY"))
            .andExpect(jsonPath("$.data.document.totalPages").value(3))
            .andExpect(jsonPath("$.data.document.totalChunks").value(8))
            .andExpect(jsonPath("$.data.document.filePath").doesNotExist())
            .andExpect(jsonPath("$.data.messages").doesNotExist())
            .andExpect(jsonPath("$.data.messageCount").value(0))
            .andReturn()

        val createdId = UUID.fromString(objectMapper.readTree(customRes.response.contentAsString).get("data").get("id").asString())
        assertTrue(customRes.response.getHeader(HttpHeaders.LOCATION)!!.endsWith("/api/v1/conversations/$createdId"))
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(createdId, readyDoc.id!!))

        // 2. Omitted title -> defaults cleanly to document title
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentId" to readyDoc.id.toString())))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.data.title").value("Giáo trình Giải tích 1"))

        // 3. Non-READY documents -> 409 DOC_409_NOT_READY
        for (doc in listOf(uploadedDoc, processingDoc, failedDoc)) {
            mockMvc.perform(
                post("/api/v1/conversations")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(mapOf("documentId" to doc.id.toString())))
            )
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.code").value("DOC_409_NOT_READY"))
        }

        // 4. Another user's READY document -> 404 DOC_404
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentId" to bobReadyDoc.id.toString())))
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404"))

        // 5. Unknown documentId -> 404 DOC_404
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentId" to UUID.randomUUID().toString())))
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("DOC_404"))

        // 6. Missing documentId or overly long title -> 400
        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Missing Doc"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("documentId" to bobReadyDoc.id.toString(), "title" to "x".repeat(256))
                    )
                )
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))
    }

    @Test
    fun `list should enforce ownership isolation, search with wildcard escaping, filter by documentId, paginate, and sort by recent activity`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-conv-list@studymind.dev")
        val (bobId, bobToken) = registerAndLogin("bob-conv-list@studymind.dev")

        val doc1 = createDocumentInDb(aliceId, "Algorithms Book", DocumentStatus.READY)
        val doc2 = createDocumentInDb(aliceId, "Database Internals", DocumentStatus.READY)
        val bobDoc = createDocumentInDb(bobId, "Bob Algorithms", DocumentStatus.READY)

        val conv1 = createConversationViaApi(aliceToken, doc1.id!!, "Alpha 100%_Sorting")
        Thread.sleep(25)
        val conv2 = createConversationViaApi(aliceToken, doc2.id!!, "Beta Indexing")
        Thread.sleep(25)
        val conv3 = createConversationViaApi(aliceToken, doc1.id!!, "Gamma Graph Theory")
        createConversationViaApi(bobToken, bobDoc.id!!, "Bob Private Algorithms")

        // Rename conv1 so its updatedAt becomes the newest -> default sort updatedAt,desc must place conv1 FIRST
        Thread.sleep(25)
        mockMvc.perform(
            patch("/api/v1/conversations/$conv1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Alpha 100%_Sorting Updated"}""")
        ).andExpect(status().isOk)

        // 1. Default list: Alice sees only her 3 conversations, ordered by updatedAt DESC (conv1, conv3, conv2)
        mockMvc.perform(
            get("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(3))
            .andExpect(jsonPath("$.data.page").value(0))
            .andExpect(jsonPath("$.data.size").value(20))
            .andExpect(jsonPath("$.data.content[0].id").value(conv1.toString()))
            .andExpect(jsonPath("$.data.content[1].id").value(conv3.toString()))
            .andExpect(jsonPath("$.data.content[2].id").value(conv2.toString()))

        // 2. Wildcard-safe case-insensitive keyword search
        mockMvc.perform(
            get("/api/v1/conversations")
                .param("keyword", "100%_SORTING")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(conv1.toString()))

        // 3. Filter by documentId + sort by title,asc + pagination
        mockMvc.perform(
            get("/api/v1/conversations")
                .param("documentId", doc1.id.toString())
                .param("sort", "title,asc")
                .param("page", "0")
                .param("size", "1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[0].id").value(conv1.toString()))
            .andExpect(jsonPath("$.data.first").value(true))
            .andExpect(jsonPath("$.data.last").value(false))

        // 4. Invalid pagination & sort -> 400
        mockMvc.perform(
            get("/api/v1/conversations")
                .param("page", "-1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_PAGINATION"))

        mockMvc.perform(
            get("/api/v1/conversations")
                .param("size", "101")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_PAGINATION"))

        mockMvc.perform(
            get("/api/v1/conversations")
                .param("sort", "userId,asc")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_SORT"))
    }

    @Test
    fun `detail and update should enforce ownership, handle deleted linked document safely, and block mass assignment`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-conv-detail@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-conv-detail@studymind.dev")

        val doc1 = createDocumentInDb(aliceId, "Physics Chapter 1", DocumentStatus.READY)
        val doc2 = createDocumentInDb(aliceId, "Chemistry Chapter 2", DocumentStatus.READY)
        val convId = createConversationViaApi(aliceToken, doc1.id!!, "Physics Q&A")

        // Seed a message to verify messageCount is reported without returning full message list
        val sessionEntity = chatSessionRepository.findById(convId).orElseThrow()
        chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = sessionEntity,
                role = MessageRole.USER,
                content = "What is Newton's second law?",
                messageOrder = 1
            )
        )

        // Owner detail -> 200
        mockMvc.perform(
            get("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.id").value(convId.toString()))
            .andExpect(jsonPath("$.data.title").value("Physics Q&A"))
            .andExpect(jsonPath("$.data.documentId").value(doc1.id.toString()))
            .andExpect(jsonPath("$.data.document.title").value("Physics Chapter 1"))
            .andExpect(jsonPath("$.data.messageCount").value(1))
            .andExpect(jsonPath("$.data.messages").doesNotExist())

        // Non-owner detail & update -> 404 CHAT_404
        mockMvc.perform(
            get("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("CHAT_404"))

        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Hijacked"}""")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("CHAT_404"))

        // Update title & attempt mass assignment (documentId / userId must be ignored!)
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "title" to "  Renamed Physics Q&A  ",
                            "documentId" to doc2.id.toString(),
                            "userId" to UUID.randomUUID().toString()
                        )
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.title").value("Renamed Physics Q&A"))
            .andExpect(jsonPath("$.data.documentId").value(doc1.id.toString()))

        // Blank title -> 400
        mockMvc.perform(
            patch("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("COMMON_400_VALIDATION"))

        // Delete the linked document -> conversation detail MUST still return 200 safely with null document!
        mockMvc.perform(
            delete("/api/v1/documents/${doc1.id}")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        mockMvc.perform(
            get("/api/v1/conversations/$convId")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.id").value(convId.toString()))
            .andExpect(jsonPath("$.data.title").value("Renamed Physics Q&A"))
            .andExpect(jsonPath("$.data.documentId").doesNotExist())
            .andExpect(jsonPath("$.data.document").doesNotExist())
            .andExpect(jsonPath("$.data.messageCount").value(1))
    }

    @Test
    fun `delete should cascade messages, sources, and links for target conversation without touching document, PDF, Qdrant, or other conversations`() {
        val (aliceId, aliceToken) = registerAndLogin("alice-conv-del@studymind.dev")
        val (_, bobToken) = registerAndLogin("bob-conv-del@studymind.dev")

        val doc = createDocumentInDb(aliceId, "Shared Study PDF", DocumentStatus.READY)
        val convToDelete = createConversationViaApi(aliceToken, doc.id!!, "Conv To Delete")
        val convToKeep = createConversationViaApi(aliceToken, doc.id!!, "Conv To Keep")

        val delSession = chatSessionRepository.findById(convToDelete).orElseThrow()
        val keepSession = chatSessionRepository.findById(convToKeep).orElseThrow()

        val delMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = delSession,
                role = MessageRole.ASSISTANT,
                content = "Answer in deleted conversation",
                messageOrder = 1,
                modelName = "openai/gpt-4o-mini"
            )
        )
        val delSource = messageSourceRepository.saveAndFlush(
            MessageSource(
                message = delMsg,
                document = doc,
                qdrantPointId = UUID.randomUUID(),
                documentName = doc.title,
                pageNumber = 1,
                excerpt = "Excerpt to cascade delete",
                relevanceScore = 0.88,
                processingVersion = 1,
                sourceOrder = 1
            )
        )
        val keepMsg = chatMessageRepository.saveAndFlush(
            ChatMessage(
                session = keepSession,
                role = MessageRole.USER,
                content = "Question in kept conversation",
                messageOrder = 1
            )
        )

        // Non-owner cannot delete -> 404
        mockMvc.perform(
            delete("/api/v1/conversations/$convToDelete")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $bobToken")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("CHAT_404"))

        // Owner deletes -> 204 No Content
        mockMvc.perform(
            delete("/api/v1/conversations/$convToDelete")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $aliceToken")
        ).andExpect(status().isNoContent)

        // Verify deleted conversation + links + messages + sources are all removed
        assertFalse(chatSessionRepository.existsById(convToDelete))
        assertTrue(chatSessionDocumentRepository.findAllBySession_Id(convToDelete).isEmpty())
        assertFalse(chatMessageRepository.existsById(delMsg.id!!))
        assertFalse(messageSourceRepository.existsById(delSource.id!!))

        // Verify Document, PDF file, Qdrant vectors, and other conversation are 100% untouched!
        assertTrue(documentRepository.existsById(doc.id!!))
        assertTrue(fileStorageService.exists(doc.filePath))
        verifyNoInteractions(vectorStoreService)

        assertTrue(chatSessionRepository.existsById(convToKeep))
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(convToKeep, doc.id!!))
        assertTrue(chatMessageRepository.existsById(keepMsg.id!!))
        assertEquals(1L, chatMessageRepository.countBySession_Id(convToKeep))
    }

    @Test
    fun `all conversation endpoints should require valid Bearer JWT`() {
        val randomId = UUID.randomUUID()
        val requests = listOf(
            post("/api/v1/conversations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentId":"$randomId"}"""),
            get("/api/v1/conversations"),
            get("/api/v1/conversations/$randomId"),
            patch("/api/v1/conversations/$randomId")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"Test"}"""),
            delete("/api/v1/conversations/$randomId")
        )

        for (req in requests) {
            mockMvc.perform(req)
                .andExpect(status().isUnauthorized)
                .andExpect(jsonPath("$.code").value("AUTH_401"))
        }

        mockMvc.perform(
            get("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer malformed.jwt.token")
        )
            .andExpect(status().isUnauthorized)
    }
}
