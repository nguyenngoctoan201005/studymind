package com.studymind.backend.persistence

import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.entity.ChatSessionDocument
import com.studymind.backend.chat.entity.ChatSessionDocumentId
import com.studymind.backend.chat.repository.ChatSessionDocumentRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@PersistenceIntegrationTest
class ChatSessionDocumentPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var documentRepository: DocumentRepository

    @Autowired
    private lateinit var chatSessionRepository: ChatSessionRepository

    @Autowired
    private lateinit var chatSessionDocumentRepository: ChatSessionDocumentRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createUser(email: String): User =
        userRepository.save(User(email = email, passwordHash = "hashed_pw", fullName = "User"))

    private fun createDocument(user: User, title: String, filePath: String): Document =
        documentRepository.save(
            Document(
                user = user,
                title = title,
                fileName = "doc.pdf",
                filePath = filePath,
                fileSize = 512L
            )
        )

    @Test
    fun `should persist composite key via EmbeddedId and MapsId and query by sessionId and documentId`() {
        // Arrange
        val user = createUser("csd.basic@studymind.dev")
        val doc1 = createDocument(user, "Doc 1", "/storage/csd/d1.pdf")
        val doc2 = createDocument(user, "Doc 2", "/storage/csd/d2.pdf")
        val session1 = chatSessionRepository.save(ChatSession(user = user, title = "Session 1"))
        val session2 = chatSessionRepository.save(ChatSession(user = user, title = "Session 2"))

        // Act
        val saved1 = chatSessionDocumentRepository.save(ChatSessionDocument(session = session1, document = doc1))
        val saved2 = chatSessionDocumentRepository.save(ChatSessionDocument(session = session1, document = doc2))
        val saved3 = chatSessionDocumentRepository.save(ChatSessionDocument(session = session2, document = doc1))
        entityManager.flushAndClear()

        val expectedId1 = ChatSessionDocumentId(sessionId = session1.id, documentId = doc1.id)
        val byCompositeId = chatSessionDocumentRepository.findById(expectedId1)
        val bySession1 = chatSessionDocumentRepository.findAllBySession_Id(session1.id!!)
        val byDoc1 = chatSessionDocumentRepository.findAllByDocument_Id(doc1.id!!)

        // Assert
        assertEquals(expectedId1, saved1.id)
        assertTrue(byCompositeId.isPresent)
        assertEquals(session1.id, byCompositeId.get().id.sessionId)
        assertEquals(doc1.id, byCompositeId.get().id.documentId)
        assertEquals(setOf(doc1.id, doc2.id), bySession1.map { it.id.documentId }.toSet())
        assertEquals(setOf(session1.id, session2.id), byDoc1.map { it.id.sessionId }.toSet())
        assertTrue(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(session1.id!!, doc1.id!!))
        assertFalse(chatSessionDocumentRepository.existsBySession_IdAndDocument_Id(session2.id!!, doc2.id!!))
        assertEquals(saved2.id.documentId, doc2.id)
        assertEquals(saved3.id.sessionId, session2.id)
    }

    @Test
    fun `should reject duplicate composite primary key at PostgreSQL level via direct INSERT`() {
        // Arrange
        val user = createUser("csd.dup@studymind.dev")
        val doc = createDocument(user, "Doc Dup", "/storage/csd/dup.pdf")
        val session = chatSessionRepository.save(ChatSession(user = user, title = "Session Dup"))
        chatSessionDocumentRepository.save(ChatSessionDocument(session = session, document = doc))
        entityManager.flushAndClear()

        // Act & Assert: use native INSERT (not JPA save/merge) to verify PostgreSQL composite PK uniqueness
        assertPostgresConstraintViolation("23505", "chat_session_documents_pkey") {
            entityManager.createNativeQuery(
                "INSERT INTO chat_session_documents (session_id, document_id) VALUES (:sessionId, :documentId)"
            )
                .setParameter("sessionId", session.id)
                .setParameter("documentId", doc.id)
                .executeUpdate()
        }
    }

    @Test
    fun `should delete all session links within transaction via deleteAllBySession_Id`() {
        // Arrange
        val user = createUser("csd.del@studymind.dev")
        val doc1 = createDocument(user, "Doc A", "/storage/csd/da.pdf")
        val doc2 = createDocument(user, "Doc B", "/storage/csd/db.pdf")
        val session1 = chatSessionRepository.save(ChatSession(user = user, title = "To Clear"))
        val session2 = chatSessionRepository.save(ChatSession(user = user, title = "Keep"))

        chatSessionDocumentRepository.save(ChatSessionDocument(session = session1, document = doc1))
        chatSessionDocumentRepository.save(ChatSessionDocument(session = session1, document = doc2))
        chatSessionDocumentRepository.save(ChatSessionDocument(session = session2, document = doc1))
        entityManager.flushAndClear()

        // Act
        val deleted = chatSessionDocumentRepository.deleteAllBySession_Id(session1.id!!)
        entityManager.flushAndClear()

        // Assert
        assertEquals(2L, deleted)
        assertTrue(chatSessionDocumentRepository.findAllBySession_Id(session1.id!!).isEmpty())
        assertEquals(1, chatSessionDocumentRepository.findAllBySession_Id(session2.id!!).size)
    }
}
