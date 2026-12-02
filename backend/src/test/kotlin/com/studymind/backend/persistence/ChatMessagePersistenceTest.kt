package com.studymind.backend.persistence

import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.chat.entity.ChatSession
import com.studymind.backend.chat.enums.MessageRole
import com.studymind.backend.chat.repository.ChatMessageRepository
import com.studymind.backend.chat.repository.ChatSessionRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest

@PersistenceIntegrationTest
class ChatMessagePersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var chatSessionRepository: ChatSessionRepository

    @Autowired
    private lateinit var chatMessageRepository: ChatMessageRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createSession(email: String): ChatSession {
        val user = userRepository.save(User(email = email, passwordHash = "hashed_pw", fullName = "User"))
        return chatSessionRepository.save(ChatSession(user = user, title = "Test Chat"))
    }

    @Test
    fun `should save USER and ASSISTANT messages, query asc and desc with pagination, last message, and count`() {
        // Arrange
        val session = createSession("msg.basic@studymind.dev")
        val m1 = chatMessageRepository.save(
            ChatMessage(
                session = session,
                role = MessageRole.USER,
                content = "Giải thích OOP?",
                messageOrder = 1,
                modelName = null
            )
        )
        val m2 = chatMessageRepository.save(
            ChatMessage(
                session = session,
                role = MessageRole.ASSISTANT,
                content = "OOP gồm 4 tính chất cơ bản.",
                messageOrder = 2,
                modelName = "openai/gpt-4o-mini"
            )
        )
        val m3 = chatMessageRepository.save(
            ChatMessage(
                session = session,
                role = MessageRole.USER,
                content = "Cho ví dụ tính đa hình?",
                messageOrder = 3
            )
        )
        entityManager.flushAndClear()

        // Act
        val ascPage0 = chatMessageRepository.findAllBySession_IdOrderByMessageOrderAsc(session.id!!, PageRequest.of(0, 2))
        val descPage0 = chatMessageRepository.findAllBySession_IdOrderByMessageOrderDesc(session.id!!, PageRequest.of(0, 2))
        val lastMessage = chatMessageRepository.findFirstBySession_IdOrderByMessageOrderDesc(session.id!!)
        val totalCount = chatMessageRepository.countBySession_Id(session.id!!)

        // Assert
        assertEquals(3, ascPage0.totalElements)
        assertEquals(listOf(m1.id, m2.id), ascPage0.content.map { it.id })
        assertEquals(listOf(1, 2), ascPage0.content.map { it.messageOrder })
        assertNull(ascPage0.content[0].modelName)
        assertEquals("openai/gpt-4o-mini", ascPage0.content[1].modelName)

        assertEquals(listOf(m3.id, m2.id), descPage0.content.map { it.id })
        assertEquals(listOf(3, 2), descPage0.content.map { it.messageOrder })

        assertNotNull(lastMessage)
        assertEquals(m3.id, lastMessage!!.id)
        assertEquals(3, lastMessage.messageOrder)
        assertEquals(3L, totalCount)
    }

    @Test
    fun `should enforce unique constraint uk_chat_messages_session_order`() {
        // Arrange
        val session = createSession("msg.dup@studymind.dev")
        chatMessageRepository.save(
            ChatMessage(
                session = session,
                role = MessageRole.USER,
                content = "First message",
                messageOrder = 1
            )
        )
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_chat_messages_session_order") {
            chatMessageRepository.save(
                ChatMessage(
                    session = session,
                    role = MessageRole.ASSISTANT,
                    content = "Duplicate order",
                    messageOrder = 1,
                    modelName = "openai/gpt-4o-mini"
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_chat_messages_assistant_model when ASSISTANT lacks modelName`() {
        // Arrange
        val session = createSession("msg.model@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_chat_messages_assistant_model") {
            chatMessageRepository.save(
                ChatMessage(
                    session = session,
                    role = MessageRole.ASSISTANT,
                    content = "Response without model name",
                    messageOrder = 1,
                    modelName = null
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_chat_messages_order when messageOrder is less than 1`() {
        // Arrange
        val session = createSession("msg.order@studymind.dev")

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_chat_messages_order") {
            chatMessageRepository.save(
                ChatMessage(
                    session = session,
                    role = MessageRole.USER,
                    content = "Invalid order",
                    messageOrder = 0
                )
            )
            entityManager.flush()
        }
    }
}
