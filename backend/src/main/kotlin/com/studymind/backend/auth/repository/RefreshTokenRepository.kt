package com.studymind.backend.auth.repository

import com.studymind.backend.auth.entity.RefreshToken
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.util.UUID

interface RefreshTokenRepository :
    JpaRepository<RefreshToken, UUID> {
    fun findByTokenHash(
        tokenHash: String
    ): RefreshToken?

    @Query(
        """
        SELECT rt
        FROM RefreshToken rt
        JOIN FETCH rt.user
        WHERE rt.tokenHash = :tokenHash
        """
    )
    fun findWithUserByTokenHash(
        @Param("tokenHash") tokenHash: String
    ): RefreshToken?

    fun findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
        tokenHash: String,
        now: Instant
    ): RefreshToken?

    fun findAllByUser_IdAndRevokedAtIsNull(
        userId: UUID
    ): List<RefreshToken>

    fun deleteByExpiresAtBefore(
        now: Instant
    ): Long

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE RefreshToken rt
        SET rt.revokedAt = CASE
            WHEN :revokedAt >= rt.createdAt THEN :revokedAt
            ELSE rt.createdAt
        END
        WHERE rt.tokenHash = :tokenHash
          AND rt.revokedAt IS NULL
          AND rt.expiresAt > :now
        """
    )
    fun revokeActiveTokenAtomically(
        @Param("tokenHash") tokenHash: String,
        @Param("revokedAt") revokedAt: Instant,
        @Param("now") now: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE RefreshToken rt
        SET rt.revokedAt = CASE
            WHEN :revokedAt >= rt.createdAt THEN :revokedAt
            ELSE rt.createdAt
        END
        WHERE rt.tokenHash = :tokenHash
          AND rt.revokedAt IS NULL
        """
    )
    fun revokeByTokenHash(
        @Param("tokenHash") tokenHash: String,
        @Param("revokedAt") revokedAt: Instant
    ): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE RefreshToken rt
        SET rt.revokedAt = CASE
            WHEN :revokedAt >= rt.createdAt THEN :revokedAt
            ELSE rt.createdAt
        END
        WHERE rt.user.id = :userId
          AND rt.revokedAt IS NULL
        """
    )
    fun revokeAllActiveByUserId(
        @Param("userId") userId: UUID,
        @Param("revokedAt") revokedAt: Instant
    ): Int

}
