package com.studymind.backend.auth.service

import com.studymind.backend.auth.entity.RefreshToken
import com.studymind.backend.auth.repository.RefreshTokenRepository
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.security.jwt.JwtService
import com.studymind.backend.security.service.RefreshTokenGenerator
import com.studymind.backend.user.entity.User
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

data class RotatedRefreshToken(
    val user: User,
    val rawRefreshToken: String
) {
    override fun toString(): String = "RotatedRefreshToken(userId=${user.id}, rawRefreshToken='[REDACTED]')"
}

@Service
class RefreshTokenService(
    private val refreshTokenRepository: RefreshTokenRepository,
    private val refreshTokenGenerator: RefreshTokenGenerator,
    private val jwtService: JwtService,
    private val clock: Clock
) {
    @Transactional
    fun issueRefreshToken(user: User): String {
        val generated = refreshTokenGenerator.generate()
        val now = clock.instant()
        val expiresAt = now.plus(jwtService.refreshTokenExpiration())

        val entity = RefreshToken(
            user = user,
            tokenHash = generated.tokenHash,
            expiresAt = expiresAt
        )
        refreshTokenRepository.saveAndFlush(entity)
        return generated.rawToken
    }

    @Transactional
    fun rotateRefreshToken(rawRefreshToken: String): RotatedRefreshToken {
        val trimmed = rawRefreshToken.trim()
        if (trimmed.isEmpty()) {
            throw BusinessException(ErrorCode.TOKEN_INVALID, "Invalid refresh token")
        }

        val tokenHash = refreshTokenGenerator.hash(trimmed)
        val now = clock.instant()

        val revokedRows = refreshTokenRepository.revokeActiveTokenAtomically(
            tokenHash = tokenHash,
            revokedAt = now,
            now = now
        )
        if (revokedRows == 0) {
            throw BusinessException(
                ErrorCode.TOKEN_INVALID,
                "Refresh token is invalid, expired, or has already been revoked"
            )
        }

        val revokedToken = refreshTokenRepository.findWithUserByTokenHash(tokenHash)
            ?: throw BusinessException(ErrorCode.TOKEN_INVALID, "Refresh token is invalid")

        val user = revokedToken.user
        if (!user.isActive) {
            throw BusinessException(ErrorCode.ACCOUNT_INACTIVE)
        }

        val newRawToken = issueRefreshToken(user)
        return RotatedRefreshToken(user = user, rawRefreshToken = newRawToken)
    }

    @Transactional
    fun revokeSingleToken(rawRefreshToken: String) {
        val trimmed = rawRefreshToken.trim()
        if (trimmed.isEmpty()) {
            return
        }
        val tokenHash = refreshTokenGenerator.hash(trimmed)
        refreshTokenRepository.revokeByTokenHash(tokenHash, clock.instant())
    }

    @Transactional
    fun revokeAllUserTokens(userId: UUID) {
        refreshTokenRepository.revokeAllActiveByUserId(userId, clock.instant())
    }
}
