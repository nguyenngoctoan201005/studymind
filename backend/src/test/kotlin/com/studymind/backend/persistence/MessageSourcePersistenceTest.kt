package com.studymind.backend.persistence

import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@PersistenceIntegrationTest
class MessageSourcePersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var documentRepository: DocumentRepository

    @Autowired
    private lateinit var chatSessionRepository: ChatSessionRepository

    @Autowired
    private lateinit var chatMessageRepository: ChatMessageRepository

    @Autowired
    private lateinit var messageSourceRepository: MessageSourceRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createFixture(email: String, filePath: String): Pair<Document, ChatMessage> {
        val user = userRepository.save(User(email = email, passwordHash = "hashed_pw", fullName = "User"))
        val doc = documentRepository.save(
            Document(
                user = user,
                title = "Algorithms Handbook",
                fileName = "algorithms.pdf",
                filePath = filePath,
                fileSize = 4096L
            )
        )
        val session = chatSessionRepository.save(ChatSession(user = user, title = "Algorithms Chat"))
        val message = chatMessageRepository.save(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = "Binary search runs in O(log n).",
                messageOrder = 1,
                modelName = "openai/gpt-4o-mini"
            )
        )
        return doc to message
    }

    @Test
    fun `should save citation sources with UUID qdrantPointId and query ordered for single and multiple messages`() {
        // Arrange
        val (doc, msg1) = createFixture("src.basic@studymind.dev", "/storage/src/algo.pdf")
        val msg2 = chatMessageRepository.save(
            ChatMessage(
                session = msg1.session,
                role = MessageRole.ASSISTANT,
                content = "Merge sort runs in O(n log n).",
                messageOrder = 2,
                modelName = "openai/gpt-4o-mini"
            )
        )
        val pointId1 = UUID.randomUUID()
        val pointId2 = UUID.randomUUID()
        val pointId3 = UUID.randomUUID()

        messageSourceRepository.save(
            MessageSource(
                message = msg1,
                document = doc,
                qdrantPointId = pointId2,
                documentName = "Algorithms Handbook",
                pageNumber = 15,
                excerpt = "Second citation excerpt.",
                relevanceScore = 0.78,
                processingVersion = 1,
                sourceOrder = 2
            )
        )
        messageSourceRepository.save(
            MessageSource(
                message = msg1,
                document = doc,
                qdrantPointId = pointId1,
                documentName = "Algorithms Handbook",
                pageNumber = 12,
                excerpt = "First citation excerpt.",
                relevanceScore = 0.94,
                processingVersion = 1,
                sourceOrder = 1
            )
        )
        messageSourceRepository.save(
            MessageSource(
                message = msg2,
                document = doc,
                qdrantPointId = pointId3,
                documentName = "Algorithms Handbook",
                pageNumber = 40,
                excerpt = "Merge sort citation excerpt.",
                relevanceScore = 0.89,
                processingVersion = 2,
                sourceOrder = 1
            )
        )
        entityManager.flushAndClear()

        // Act
        val singleMessageSources = messageSourceRepository.findAllByMessage_IdOrderBySourceOrderAsc(msg1.id!!)
        val multiMessageSources = messageSourceRepository.findAllByMessage_IdInOrderByMessage_IdAscSourceOrderAsc(
            listOf(msg1.id!!, msg2.id!!)
        )

        // Assert
        assertEquals(2, singleMessageSources.size)
        assertEquals(listOf(1, 2), singleMessageSources.map { it.sourceOrder })
        assertEquals(listOf(pointId1, pointId2), singleMessageSources.map { it.qdrantPointId })
        assertNotNull(singleMessageSources[0].id)
        assertEquals(12, singleMessageSources[0].pageNumber)
        assertEquals(0.94, singleMessageSources[0].relevanceScore)
        assertEquals(1, singleMessageSources[0].processingVersion)

        assertEquals(3, multiMessageSources.size)
        assertEquals(setOf(pointId1, pointId2, pointId3), multiMessageSources.map { it.qdrantPointId }.toSet())
        val groupedByMessage = multiMessageSources.groupBy { it.message.id }
        assertEquals(listOf(1, 2), groupedByMessage[msg1.id]!!.map { it.sourceOrder })
        assertEquals(listOf(1), groupedByMessage[msg2.id]!!.map { it.sourceOrder })
    }

    @Test
    fun `should enforce check constraint ck_message_sources_page when pageNumber is less than 1`() {
        // Arrange
        val (doc, msg) = createFixture("src.page@studymind.dev", "/storage/src/page.pdf")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_message_sources_page") {
            messageSourceRepository.save(
                MessageSource(
                    message = msg,
                    document = doc,
                    qdrantPointId = UUID.randomUUID(),
                    documentName = "Algorithms Handbook",
                    pageNumber = 0,
                    excerpt = "Invalid page",
                    relevanceScore = 0.5,
                    processingVersion = 1,
                    sourceOrder = 1
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_message_sources_score when relevanceScore is outside -1 to 1`() {
        // Arrange
        val (doc, msg) = createFixture("src.score@studymind.dev", "/storage/src/score.pdf")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_message_sources_score") {
            messageSourceRepository.save(
                MessageSource(
                    message = msg,
                    document = doc,
                    qdrantPointId = UUID.randomUUID(),
                    documentName = "Algorithms Handbook",
                    pageNumber = 1,
                    excerpt = "Out of range score",
                    relevanceScore = 1.5,
                    processingVersion = 1,
                    sourceOrder = 1
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraints for processingVersion and sourceOrder and unique uk_message_sources_order`() {
        // Arrange
        val (doc, msg) = createFixture("src.ver@studymind.dev", "/storage/src/ver.pdf")

        // Act & Assert: invalid processingVersion
        assertPostgresConstraintViolation("23514", "ck_message_sources_version") {
            messageSourceRepository.save(
                MessageSource(
                    message = msg,
                    document = doc,
                    qdrantPointId = UUID.randomUUID(),
                    documentName = "Algorithms Handbook",
                    pageNumber = 1,
                    excerpt = "Invalid version",
                    relevanceScore = 0.8,
                    processingVersion = 0,
                    sourceOrder = 1
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_message_sources_order when sourceOrder is less than 1`() {
        // Arrange
        val (doc, msg) = createFixture("src.order@studymind.dev", "/storage/src/order.pdf")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_message_sources_order") {
            messageSourceRepository.save(
                MessageSource(
                    message = msg,
                    document = doc,
                    qdrantPointId = UUID.randomUUID(),
                    documentName = "Algorithms Handbook",
                    pageNumber = 1,
                    excerpt = "Invalid order",
                    relevanceScore = 0.8,
                    processingVersion = 1,
                    sourceOrder = 0
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce unique constraint uk_message_sources_order on message_id and source_order`() {
        // Arrange
        val (doc, msg) = createFixture("src.dup@studymind.dev", "/storage/src/dup.pdf")
        messageSourceRepository.save(
            MessageSource(
                message = msg,
                document = doc,
                qdrantPointId = UUID.randomUUID(),
                documentName = "Algorithms Handbook",
                pageNumber = 1,
                excerpt = "First source",
                relevanceScore = 0.85,
                processingVersion = 1,
                sourceOrder = 1
            )
        )
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_message_sources_order") {
            messageSourceRepository.save(
                MessageSource(
                    message = msg,
                    document = doc,
                    qdrantPointId = UUID.randomUUID(),
                    documentName = "Algorithms Handbook",
                    pageNumber = 2,
                    excerpt = "Duplicate source order",
                    relevanceScore = 0.75,
                    processingVersion = 1,
                    sourceOrder = 1
                )
            )
            entityManager.flush()
        }
    }
}
