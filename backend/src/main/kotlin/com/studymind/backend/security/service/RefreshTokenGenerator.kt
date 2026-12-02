package com.studymind.backend.security.service

import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat

class GeneratedRefreshToken(
    val rawToken: String,
    val tokenHash: String
) {
    override fun toString(): String = "GeneratedRefreshToken(rawToken='[REDACTED]', tokenHash='[REDACTED]')"
}

@Component
class RefreshTokenGenerator {
    private val secureRandom = SecureRandom()
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val hexFormat = HexFormat.of()

    fun generate(): GeneratedRefreshToken {
        val randomBytes = ByteArray(TOKEN_BYTE_LENGTH)
        secureRandom.nextBytes(randomBytes)
        val rawToken = urlEncoder.encodeToString(randomBytes)
        return GeneratedRefreshToken(
            rawToken = rawToken,
            tokenHash = hash(rawToken)
        )
    }

    fun hash(rawToken: String): String {
        require(rawToken.isNotBlank()) { "Refresh token must not be blank" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawToken.toByteArray(StandardCharsets.UTF_8))
        return hexFormat.formatHex(digest)
    }

    companion object {
        const val TOKEN_BYTE_LENGTH = 32
    }
}
