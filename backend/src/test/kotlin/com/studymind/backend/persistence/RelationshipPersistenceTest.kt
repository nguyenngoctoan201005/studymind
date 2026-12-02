package com.studymind.backend.persistence

import com.studymind.backend.auth.entity.RefreshToken
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.ChatSessionDocument
import com.studymind.backend.chat.entity.ChatSessionDocumentId
import com.studymind.backend.chat.entity.MessageSource
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.chat.repository.MessageSourceRepository
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.entity.DocumentSummary
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@PersistenceIntegrationTest
class RelationshipPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired
    private lateinit var subjectRepository: SubjectRepository

    @Autowired
    private lateinit var documentRepository: DocumentRepository

    @Autowired
    private lateinit var documentSummaryRepository: DocumentSummaryRepository

    @Autowired
    private lateinit var chatSessionRepository: ChatSessionRepository

    @Autowired
    private lateinit var chatSessionDocumentRepository: ChatSessionDocumentRepository

    @Autowired
    private lateinit var chatMessageRepository: ChatMessageRepository

    @Autowired
    private lateinit var messageSourceRepository: MessageSourceRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private data class FullGraphIds(
        val userId: UUID,
        val refreshTokenId: UUID,
        val subjectId: UUID,
        val documentId: UUID,
        val summaryId: UUID,
        val sessionId: UUID,
        val sessionDocId: ChatSessionDocumentId,
        val messageId: UUID,
        val sourceId: UUID,
        val qdrantPointId: UUID
    )

    private fun createFullGraph(prefix: String): FullGraphIds {
        val user = userRepository.save(
            User(email = "$prefix@studymind.dev", passwordHash = "hashed_pw", fullName = "User $prefix")
        )
        val refreshToken = refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "hash_$prefix",
                expiresAt = Instant.now().plus(7, ChronoUnit.DAYS)
            )
        )
        val subject = subjectRepository.save(
            Subject(user = user, name = "Subject $prefix", description = "Desc $prefix")
        )
        val document = documentRepository.save(
            Document(
                user = user,
                subject = subject,
                title = "Document $prefix",
                fileName = "$prefix.pdf",
                filePath = "/storage/$prefix.pdf",
                fileSize = 2048L,
                status = com.studymind.backend.document.enums.DocumentStatus.READY,
                totalPages = 10,
                totalChunks = 15,
                processingVersion = 1,
                processedAt = Instant.now()
            )
        )
        val summary = documentSummaryRepository.save(
            DocumentSummary(
                document = document,
                summaryType = SummaryType.SHORT,
                content = "Summary content for $prefix",
                modelName = "openai/gpt-4o-mini",
                processingVersion = 1
            )
        )
        val session = chatSessionRepository.save(
            ChatSession(user = user, title = "Session $prefix")
        )
        val sessionDoc = chatSessionDocumentRepository.save(
            ChatSessionDocument(session = session, document = document)
        )
        val message = chatMessageRepository.save(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = "Assistant answer for $prefix",
                messageOrder = 1,
                modelName = "openai/gpt-4o-mini"
            )
        )
        val pointId = UUID.randomUUID()
        val source = messageSourceRepository.save(
            MessageSource(
                message = message,
                document = document,
                qdrantPointId = pointId,
                documentName = "Document $prefix",
                pageNumber = 3,
                excerpt = "Citation snapshot excerpt for $prefix",
                relevanceScore = 0.91,
                processingVersion = 1,
                sourceOrder = 1
            )
        )
        entityManager.flushAndClear()

        return FullGraphIds(
            userId = user.id!!,
            refreshTokenId = refreshToken.id!!,
            subjectId = subject.id!!,
            documentId = document.id!!,
            summaryId = summary.id!!,
            sessionId = session.id!!,
            sessionDocId = sessionDoc.id,
            messageId = message.id!!,
            sourceId = source.id!!,
            qdrantPointId = pointId
        )
    }

    @Test
    fun `deleting Subject should NOT delete Document and should set Document subject to NULL (fk_documents_subject ON DELETE SET NULL)`() {
        // Arrange
        val ids = createFullGraph("del_subject")

        // Act
        subjectRepository.deleteById(ids.subjectId)
        entityManager.flushAndClear()

        // Assert
        assertFalse(subjectRepository.existsById(ids.subjectId))
        val doc = documentRepository.findById(ids.documentId).orElse(null)
        assertNotNull(doc)
        assertNull(doc!!.subject)
    }

    @Test
    fun `deleting Document should cascade delete DocumentSummary and ChatSessionDocument, and set MessageSource document to NULL while preserving citation snapshot`() {
        // Covers:
        // - fk_document_summaries_document (ON DELETE CASCADE)
        // - fk_chat_session_documents_document (ON DELETE CASCADE)
        // - fk_message_sources_document (ON DELETE SET NULL)

        // Arrange
        val ids = createFullGraph("del_document")

        // Act
        documentRepository.deleteById(ids.documentId)
        entityManager.flushAndClear()

        // Assert
        assertFalse(documentRepository.existsById(ids.documentId))
        assertFalse(documentSummaryRepository.existsById(ids.summaryId))
        assertFalse(chatSessionDocumentRepository.existsById(ids.sessionDocId))

        // MessageSource must remain with document = NULL and full Citation Snapshot preserved
        val source = messageSourceRepository.findById(ids.sourceId).orElse(null)
        assertNotNull(source)
        assertNull(source!!.document)
        assertEquals(ids.qdrantPointId, source.qdrantPointId)
        assertEquals("Document del_document", source.documentName)
        assertEquals(3, source.pageNumber)
        assertEquals("Citation snapshot excerpt for del_document", source.excerpt)
        assertEquals(0.91, source.relevanceScore)
        assertEquals(1, source.processingVersion)
        assertEquals(1, source.sourceOrder)

        // Session and Message must also remain intact
        assertTrue(chatSessionRepository.existsById(ids.sessionId))
        assertTrue(chatMessageRepository.existsById(ids.messageId))
    }

    @Test
    fun `deleting ChatSession should cascade delete ChatSessionDocument, ChatMessage, and MessageSource`() {
        // Covers:
        // - fk_chat_session_documents_session (ON DELETE CASCADE)
        // - fk_chat_messages_session (ON DELETE CASCADE)
        // - transitive fk_message_sources_message (ON DELETE CASCADE)

        // Arrange
        val ids = createFullGraph("del_session")

        // Act
        chatSessionRepository.deleteById(ids.sessionId)
        entityManager.flushAndClear()

        // Assert
        assertFalse(chatSessionRepository.existsById(ids.sessionId))
        assertFalse(chatSessionDocumentRepository.existsById(ids.sessionDocId))
        assertFalse(chatMessageRepository.existsById(ids.messageId))
        assertFalse(messageSourceRepository.existsById(ids.sourceId))
        // Document and User must remain intact
        assertTrue(documentRepository.existsById(ids.documentId))
        assertTrue(userRepository.existsById(ids.userId))
    }

    @Test
    fun `deleting ChatMessage should cascade delete MessageSource (fk_message_sources_message ON DELETE CASCADE)`() {
        // Arrange
        val ids = createFullGraph("del_message")

        // Act
        chatMessageRepository.deleteById(ids.messageId)
        entityManager.flushAndClear()

        // Assert
        assertFalse(chatMessageRepository.existsById(ids.messageId))
        assertFalse(messageSourceRepository.existsById(ids.sourceId))
        assertTrue(chatSessionRepository.existsById(ids.sessionId))
        assertTrue(documentRepository.existsById(ids.documentId))
    }

    @Test
    fun `deleting User should cascade delete all dependent PostgreSQL records while leaving other users untouched`() {
        // Covers:
        // - fk_refresh_tokens_user (ON DELETE CASCADE)
        // - fk_subjects_user (ON DELETE CASCADE)
        // - fk_documents_user (ON DELETE CASCADE)
        // - fk_chat_sessions_user (ON DELETE CASCADE)
        // plus transitive cascades into document_summaries, chat_session_documents, chat_messages, message_sources

        // Arrange
        val target = createFullGraph("del_user_target")
        val survivor = createFullGraph("del_user_survivor")

        // Act
        userRepository.deleteById(target.userId)
        entityManager.flushAndClear()

        // Assert: target user and all 8 dependent tables cleared
        assertFalse(userRepository.existsById(target.userId))
        assertFalse(refreshTokenRepository.existsById(target.refreshTokenId))
        assertFalse(subjectRepository.existsById(target.subjectId))
        assertFalse(documentRepository.existsById(target.documentId))
        assertFalse(documentSummaryRepository.existsById(target.summaryId))
        assertFalse(chatSessionRepository.existsById(target.sessionId))
        assertFalse(chatSessionDocumentRepository.existsById(target.sessionDocId))
        assertFalse(chatMessageRepository.existsById(target.messageId))
        assertFalse(messageSourceRepository.existsById(target.sourceId))

        // Assert: survivor user and all dependent records remain completely intact
        assertTrue(userRepository.existsById(survivor.userId))
        assertTrue(refreshTokenRepository.existsById(survivor.refreshTokenId))
        assertTrue(subjectRepository.existsById(survivor.subjectId))
        assertTrue(documentRepository.existsById(survivor.documentId))
        assertTrue(documentSummaryRepository.existsById(survivor.summaryId))
        assertTrue(chatSessionRepository.existsById(survivor.sessionId))
        assertTrue(chatSessionDocumentRepository.existsById(survivor.sessionDocId))
        assertTrue(chatMessageRepository.existsById(survivor.messageId))
        assertTrue(messageSourceRepository.existsById(survivor.sourceId))
    }
}
