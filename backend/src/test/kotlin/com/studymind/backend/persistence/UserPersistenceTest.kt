package com.studymind.backend.persistence

import com.studymind.backend.user.entity.User
import com.studymind.backend.user.enums.UserRole
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext

@PersistenceIntegrationTest
class UserPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @Test
    fun `should isolate JPA test context from Qdrant and AI beans`() {
        assertFalse(applicationContext.containsBean("qdrantRestClient"))
        assertFalse(applicationContext.containsBean("qdrantHealthIndicator"))
    }

    @Test
    fun `should save and retrieve user with auto-generated UUID, defaults, and timestamps`() {
        // Arrange
        val user = User(
            email = "alice@studymind.dev",
            passwordHash = "hashed_password_value",
            fullName = "Alice Nguyen"
        )

        // Act
        val saved = userRepository.save(user)
        entityManager.flushAndClear()
        val found = userRepository.findById(saved.id!!).orElse(null)

        // Assert
        assertNotNull(saved.id)
        assertNotNull(found)
        assertEquals(saved.id, found.id)
        assertEquals("alice@studymind.dev", found.email)
        assertEquals("hashed_password_value", found.passwordHash)
        assertEquals("Alice Nguyen", found.fullName)
        assertEquals(UserRole.USER, found.role)
        assertTrue(found.isActive)
        assertNotNull(found.createdAt)
        assertNotNull(found.updatedAt)
    }

    @Test
    fun `should normalize email to trimmed lowercase on persist and update`() {
        // Arrange
        val user = User(
            email = "  Bob.Tran@StudyMind.DEV  ",
            passwordHash = "hashed_pw",
            fullName = "Bob Tran"
        )

        // Act
        val saved = userRepository.save(user)
        entityManager.flushAndClear()

        val loaded = userRepository.findById(saved.id!!).orElseThrow()
        assertEquals("bob.tran@studymind.dev", loaded.email)

        loaded.email = "  NEW.BOB@StudyMind.DEV "
        userRepository.save(loaded)
        entityManager.flushAndClear()
        val updated = userRepository.findById(saved.id!!).orElseThrow()

        // Assert
        assertEquals("new.bob@studymind.dev", updated.email)
    }

    @Test
    fun `should find user by email and check existence via derived queries`() {
        // Arrange
        userRepository.save(
            User(
                email = "query.user@studymind.dev",
                passwordHash = "hashed_pw",
                fullName = "Query User",
                role = UserRole.ADMIN
            )
        )
        entityManager.flushAndClear()

        // Act
        val found = userRepository.findByEmail("query.user@studymind.dev")
        val missing = userRepository.findByEmail("missing@studymind.dev")
        val exists = userRepository.existsByEmail("query.user@studymind.dev")
        val notExists = userRepository.existsByEmail("missing@studymind.dev")

        // Assert
        assertNotNull(found)
        assertEquals(UserRole.ADMIN, found!!.role)
        assertNull(missing)
        assertTrue(exists)
        assertFalse(notExists)
    }

    @Test
    fun `should enforce unique constraint uk_users_email`() {
        // Arrange
        userRepository.save(
            User(
                email = "duplicate@studymind.dev",
                passwordHash = "hash_1",
                fullName = "User One"
            )
        )
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_users_email") {
            userRepository.save(
                User(
                    email = "  DUPLICATE@StudyMind.DEV ",
                    passwordHash = "hash_2",
                    fullName = "User Two"
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should update updatedAt while keeping createdAt immutable`() {
        // Arrange
        val saved = userRepository.save(
            User(
                email = "timestamps@studymind.dev",
                passwordHash = "hash_ts",
                fullName = "Initial Name"
            )
        )
        entityManager.flushAndClear()
        val initial = userRepository.findById(saved.id!!).orElseThrow()

        // Act
        initial.fullName = "Updated Name"
        userRepository.save(initial)
        entityManager.flushAndClear()
        val afterUpdate = userRepository.findById(saved.id!!).orElseThrow()

        // Assert
        assertEquals(initial.createdAt, afterUpdate.createdAt)
        assertNotNull(afterUpdate.updatedAt)
        assertFalse(afterUpdate.updatedAt!!.isBefore(initial.updatedAt))
    }
}
