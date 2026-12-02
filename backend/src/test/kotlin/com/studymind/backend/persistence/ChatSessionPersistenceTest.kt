package com.studymind.backend.persistence

import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.repository.ChatSessionRepository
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
import org.springframework.data.domain.PageRequest
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit

@PersistenceIntegrationTest
class ChatSessionPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var chatSessionRepository: ChatSessionRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createUser(email: String): User =
        userRepository.save(User(email = email, passwordHash = "hashed_pw", fullName = "User"))

    @Test
    fun `should support CRUD with default title and title trimming`() {
        // Arrange
        val user = createUser("chat.crud@studymind.dev")
        val saved = chatSessionRepository.save(ChatSession(user = user))
        entityManager.flushAndClear()

        // Act - Read & Update
        val loaded = chatSessionRepository.findByIdAndUser_Id(saved.id!!, user.id!!)
        assertNotNull(loaded)
        assertEquals("Cuộc trò chuyện mới", loaded!!.title)
        assertNotNull(loaded.createdAt)
        assertNotNull(loaded.updatedAt)

        loaded.title = "  Ôn tập Chương 1  "
        chatSessionRepository.save(loaded)
        entityManager.flushAndClear()

        val updated = chatSessionRepository.findByIdAndUser_Id(saved.id!!, user.id!!)
        assertEquals("Ôn tập Chương 1", updated!!.title)

        // Act - Delete
        chatSessionRepository.delete(updated)
        entityManager.flushAndClear()

        // Assert
        assertNull(chatSessionRepository.findByIdAndUser_Id(saved.id!!, user.id!!))
    }

    @Test
    fun `should isolate sessions by userId, sort by updatedAt descending, and paginate`() {
        // Arrange
        val owner = createUser("chat.owner@studymind.dev")
        val other = createUser("chat.other@studymind.dev")

        val sOld = chatSessionRepository.save(ChatSession(user = owner, title = "Oldest"))
        val sMid = chatSessionRepository.save(ChatSession(user = owner, title = "Middle"))
        val sNew = chatSessionRepository.save(ChatSession(user = owner, title = "Newest"))
        val otherSession = chatSessionRepository.save(ChatSession(user = other, title = "Other User Session"))
        entityManager.flushAndClear()

        // Set deterministic distinct updated_at values to avoid timestamp ties
        val base = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        entityManager.createNativeQuery("UPDATE chat_sessions SET updated_at = :ts WHERE id = :id")
            .setParameter("ts", Timestamp.from(base.minus(3, ChronoUnit.HOURS)))
            .setParameter("id", sOld.id)
            .executeUpdate()
        entityManager.createNativeQuery("UPDATE chat_sessions SET updated_at = :ts WHERE id = :id")
            .setParameter("ts", Timestamp.from(base.minus(2, ChronoUnit.HOURS)))
            .setParameter("id", sMid.id)
            .executeUpdate()
        entityManager.createNativeQuery("UPDATE chat_sessions SET updated_at = :ts WHERE id = :id")
            .setParameter("ts", Timestamp.from(base.minus(1, ChronoUnit.HOURS)))
            .setParameter("id", sNew.id)
            .executeUpdate()
        entityManager.flushAndClear()

        // Act
        val page0 = chatSessionRepository.findAllByUser_IdOrderByUpdatedAtDesc(owner.id!!, PageRequest.of(0, 2))
        val page1 = chatSessionRepository.findAllByUser_IdOrderByUpdatedAtDesc(owner.id!!, PageRequest.of(1, 2))

        // Assert
        assertEquals(3, page0.totalElements)
        assertEquals(listOf("Newest", "Middle"), page0.content.map { it.title })
        assertEquals(listOf("Oldest"), page1.content.map { it.title })
        assertTrue(chatSessionRepository.existsByIdAndUser_Id(sNew.id!!, owner.id!!))
        assertFalse(chatSessionRepository.existsByIdAndUser_Id(otherSession.id!!, owner.id!!))
        assertNull(chatSessionRepository.findByIdAndUser_Id(otherSession.id!!, owner.id!!))
    }

    @Test
    fun `should enforce check constraint ck_chat_sessions_title when title is blank`() {
        // Arrange
        val user = createUser("chat.blank@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_chat_sessions_title") {
            chatSessionRepository.save(ChatSession(user = user, title = "   "))
            entityManager.flush()
        }
    }
}
