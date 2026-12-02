package com.studymind.backend.persistence

import com.studymind.backend.auth.entity.RefreshToken
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.user.entity.User
import com.studymind.backend.user.repository.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.temporal.ChronoUnit

@PersistenceIntegrationTest
class RefreshTokenPersistenceTest {

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var refreshTokenRepository: RefreshTokenRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private fun createUser(email: String): User =
        userRepository.save(
            User(
                email = email,
                passwordHash = "hashed_pw",
                fullName = "Test User"
            )
        )

    @Test
    fun `should save refresh token and find by tokenHash`() {
        // Arrange
        val user = createUser("rt.basic@studymind.dev")
        val expiresAt = Instant.now().plus(7, ChronoUnit.DAYS)
        val token = RefreshToken(
            user = user,
            tokenHash = "sha256_token_hash_001",
            expiresAt = expiresAt
        )

        // Act
        val saved = refreshTokenRepository.save(token)
        entityManager.flushAndClear()
        val found = refreshTokenRepository.findByTokenHash("sha256_token_hash_001")

        // Assert
        assertNotNull(saved.id)
        assertNotNull(found)
        assertEquals(saved.id, found!!.id)
        assertEquals("sha256_token_hash_001", found.tokenHash)
        assertNull(found.revokedAt)
        assertNotNull(found.createdAt)
    }

    @Test
    fun `should return valid non-revoked non-expired token and filter out expired or revoked tokens`() {
        // Arrange
        val user = createUser("rt.filter@studymind.dev")
        val now = Instant.now()

        val validToken = refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "hash_valid",
                expiresAt = now.plus(3, ChronoUnit.DAYS)
            )
        )
        val expiringSoonToken = refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "hash_expired_relative_to_future",
                expiresAt = now.plus(10, ChronoUnit.SECONDS)
            )
        )
        val revokedToken = refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "hash_revoked",
                expiresAt = now.plus(3, ChronoUnit.DAYS),
                revokedAt = now.plus(1, ChronoUnit.SECONDS)
            )
        )
        entityManager.flushAndClear()

        // Act
        val validResult = refreshTokenRepository.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
            "hash_valid",
            now
        )
        val expiredResult = refreshTokenRepository.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
            expiringSoonToken.tokenHash,
            now.plus(60, ChronoUnit.SECONDS)
        )
        val revokedResult = refreshTokenRepository.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
            revokedToken.tokenHash,
            now
        )
        val activeUserTokens = refreshTokenRepository.findAllByUser_IdAndRevokedAtIsNull(user.id!!)

        // Assert
        assertNotNull(validResult)
        assertEquals(validToken.id, validResult!!.id)
        assertNull(expiredResult)
        assertNull(revokedResult)
        assertEquals(2, activeUserTokens.size)
        assertEquals(setOf("hash_valid", "hash_expired_relative_to_future"), activeUserTokens.map { it.tokenHash }.toSet())
    }

    @Test
    fun `should delete expired tokens within transaction via deleteByExpiresAtBefore`() {
        // Arrange
        val user = createUser("rt.delete@studymind.dev")
        val now = Instant.now()

        refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "hash_short_lived",
                expiresAt = now.plus(5, ChronoUnit.SECONDS)
            )
        )
        refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "hash_long_lived",
                expiresAt = now.plus(7, ChronoUnit.DAYS)
            )
        )
        entityManager.flushAndClear()

        // Act
        val deletedCount = refreshTokenRepository.deleteByExpiresAtBefore(now.plus(1, ChronoUnit.MINUTES))
        entityManager.flushAndClear()

        // Assert
        assertEquals(1L, deletedCount)
        assertNull(refreshTokenRepository.findByTokenHash("hash_short_lived"))
        assertNotNull(refreshTokenRepository.findByTokenHash("hash_long_lived"))
    }

    @Test
    fun `should enforce unique constraint uk_refresh_tokens_token_hash`() {
        // Arrange
        val user = createUser("rt.unique@studymind.dev")
        val expiresAt = Instant.now().plus(1, ChronoUnit.DAYS)
        refreshTokenRepository.save(
            RefreshToken(
                user = user,
                tokenHash = "duplicate_hash",
                expiresAt = expiresAt
            )
        )
        entityManager.flushAndClear()

        // Act & Assert
        assertPostgresConstraintViolation("23505", "uk_refresh_tokens_token_hash") {
            refreshTokenRepository.save(
                RefreshToken(
                    user = user,
                    tokenHash = "duplicate_hash",
                    expiresAt = expiresAt.plus(1, ChronoUnit.HOURS)
                )
            )
            entityManager.flush()
        }
    }

    @Test
    fun `should enforce check constraint ck_refresh_tokens_expiration when expiresAt is not after createdAt`() {
        // Arrange
        val user = createUser("rt.check.exp@studymind.dev")
        val pastInstant = Instant.now().minus(1, ChronoUnit.HOURS)

        // Act & Assert
        assertPostgresConstraintViolation("23514", "ck_refresh_tokens_expiration") {
            refreshTokenRepository.save(
                RefreshToken(
                    user = user,
                    tokenHash = "invalid_expiration_hash",
                    expiresAt = pastInstant
                )
            )
            entityManager.flush()
        }
    }
}
