package com.studymind.backend.chat

import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.llm.LlmGenerationOptions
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
import com.studymind.backend.user.repository.UserRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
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
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("persistence-test")
@ContextConfiguration(initializers = [TestDatabaseUrlGuard::class])
@Import(
    TestDatabaseConnectionGuardConfig::class,
    ChatSseStreamingIntegrationTest.StreamingFakeConfig::class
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
        "app.ai.openrouter.model=mock-stream-model",
        "spring.autoconfigure.exclude=org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
    ]
)
class ChatSseStreamingIntegrationTest {

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var refreshTokenRepository: RefreshTokenRepository
    @Autowired private lateinit var documentRepository: DocumentRepository
    @Autowired private lateinit var chatSessionRepository: ChatSessionRepository
    @Autowired private lateinit var chatSessionDocumentRepository: ChatSessionDocumentRepository
    @Autowired private lateinit var chatMessageRepository: ChatMessageRepository
    @Autowired private lateinit var messageSourceRepository: MessageSourceRepository

    @BeforeEach
    @AfterEach
    fun cleanUp() {
        messageSourceRepository.deleteAll()
        chatMessageRepository.deleteAll()
        chatSessionDocumentRepository.deleteAll()
        chatSessionRepository.deleteAll()
        documentRepository.deleteAll()
        refreshTokenRepository.deleteAll()
        userRepository.deleteAll()
    }

    @Test
    fun `POST messages stream emits status, sources, delta chunks, done event and persists answer`() {
        val token = registerAndLogin("stream-user@studymind.test")
        val user = userRepository.findByEmail("stream-user@studymind.test")!!
        val doc = documentRepository.saveAndFlush(
            Document(
                user = user,
                title = "Giải tích 1",
                fileName = "giai-tich.pdf",
                filePath = "test/${UUID.randomUUID()}.pdf",
                fileSize = 2048L,
                status = DocumentStatus.READY,
                totalPages = 10,
                totalChunks = 3,
                processingVersion = 1,
                processedAt = Instant.now()
            )
        )

        val convJson = mockMvc.perform(
            post("/api/v1/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("documentIds" to listOf(doc.id.toString()))))
        )
            .andExpect(status().isCreated)
            .andReturn().response.contentAsString
        val convId = UUID.fromString(objectMapper.readTree(convJson).path("data").path("id").asString())

        val mvcResult = mockMvc.perform(
            post("/api/v1/conversations/$convId/messages/stream")
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .content(objectMapper.writeValueAsString(mapOf("content" to "Đạo hàm của x^2 là gì?")))
        )
            .andExpect(request().asyncStarted())
            .andReturn()

        val sseBody = mockMvc.perform(asyncDispatch(mvcResult))
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        assertTrue(sseBody.contains("event:status"), "Expected status SSE event in:\n$sseBody")
        assertTrue(sseBody.contains("event:sources"), "Expected sources SSE event in:\n$sseBody")
        assertTrue(sseBody.contains("event:delta"), "Expected delta SSE event in:\n$sseBody")
        assertTrue(sseBody.contains("event:done"), "Expected done SSE event in:\n$sseBody")
        assertTrue(sseBody.contains("2x"), "Expected streamed math content in:\n$sseBody")

        // Verify persisted USER + ASSISTANT messages in PostgreSQL
        val persisted = chatMessageRepository.findAll()
        assertEquals(2, persisted.size)
        assertTrue(persisted.any { it.content.contains("2x") })
    }

    private fun registerAndLogin(email: String): String {
        mockMvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to "StrongPass123!", "fullName" to "Stream User")))
        ).andExpect(status().isCreated)

        val loginRes = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to "StrongPass123!")))
        ).andExpect(status().isOk).andReturn().response.contentAsString

        return objectMapper.readTree(loginRes).path("data").path("accessToken").asString()
    }

    @TestConfiguration
    class StreamingFakeConfig {
        @Bean
        @Primary
        fun fakeEmbeddingService(): EmbeddingService = object : EmbeddingService {
            override fun embedTexts(texts: List<String>): List<FloatArray> = texts.map { FloatArray(1024) { 0.05f } }
        }

        @Bean
        @Primary
        fun fakeVectorStoreService(): VectorStoreService = object : VectorStoreService {
            override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) = Unit
            override fun verifyDocumentVersionChunkCount(documentId: UUID, userId: UUID, processingVersion: Int, expectedCount: Int) = Unit
            override fun countDocumentVectors(documentId: UUID, userId: UUID, processingVersion: Int?): Long = 1L
            override fun searchMultiDocumentChunks(
                queryVector: FloatArray,
                userId: UUID,
                documentScopes: List<DocumentVectorScope>,
                topK: Int,
                similarityThreshold: Double
            ): List<RetrievedChunk> {
                val scope = documentScopes.firstOrNull() ?: return emptyList()
                return listOf(
                    RetrievedChunk(
                        pointId = UUID.randomUUID(),
                        chunkId = "${scope.documentId}:1:0",
                        documentId = scope.documentId,
                        userId = userId,
                        pageNumber = 2,
                        chunkIndex = 0,
                        processingVersion = scope.processingVersion,
                        content = "Quy tắc đạo hàm lũy thừa: (x^n)' = n*x^(n-1). Do đó đạo hàm của x^2 là 2x.",
                        score = 0.88
                    )
                )
            }
            override fun getDocumentChunksOrdered(documentId: UUID, userId: UUID, processingVersion: Int, maxChunks: Int): List<DocumentChunk> = emptyList()
            override fun deleteDocumentVectors(documentId: UUID, userId: UUID) = Unit
            override fun deleteDocumentVersionVectors(documentId: UUID, userId: UUID, processingVersion: Int) = Unit
        }

        @Bean
        @Primary
        fun fakeLlmService(): LlmService = object : LlmService {
            override fun generate(messages: List<LlmMessage>): LlmResult =
                LlmResult("Theo tài liệu, đạo hàm của \$x^2\$ là \$2x\$ [1].", "mock-stream-model")

            override fun streamGenerate(
                messages: List<LlmMessage>,
                options: LlmGenerationOptions,
                onDelta: (String) -> Unit
            ): LlmResult {
                val chunks = listOf("Theo tài liệu, ", "đạo hàm của \$x^2\$ ", "là \$2x\$ [1].")
                chunks.forEach { onDelta(it) }
                return LlmResult(chunks.joinToString(""), "mock-stream-model")
            }
        }
    }
}
