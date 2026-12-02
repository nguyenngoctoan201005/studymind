package com.studymind.backend.security.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration
import java.util.Base64

@ConfigurationProperties(prefix = "app.security.jwt")
class JwtProperties(
    val secret: String,
    val issuer: String,
    val audience: String,
    val accessTokenExpiration: Duration,
    val refreshTokenExpiration: Duration
) {
    init {
        require(secret.isNotBlank()) {
            "app.security.jwt.secret must not be blank"
        }
        val decoded = try {
            Base64.getDecoder().decode(secret.trim())
        } catch (ex: IllegalArgumentException) {
            throw IllegalArgumentException(
                "app.security.jwt.secret must be a valid Base64-encoded string",
                ex
            )
        }
        require(decoded.size >= MIN_SECRET_BYTES) {
            "app.security.jwt.secret must decode to at least $MIN_SECRET_BYTES bytes"
        }
        require(issuer.isNotBlank()) {
            "app.security.jwt.issuer must not be blank"
        }
        require(audience.isNotBlank()) {
            "app.security.jwt.audience must not be blank"
        }
        require(!accessTokenExpiration.isZero && !accessTokenExpiration.isNegative) {
            "app.security.jwt.access-token-expiration must be positive"
        }
        require(!refreshTokenExpiration.isZero && !refreshTokenExpiration.isNegative) {
            "app.security.jwt.refresh-token-expiration must be positive"
        }
        require(refreshTokenExpiration > accessTokenExpiration) {
            "app.security.jwt.refresh-token-expiration must be greater than access-token-expiration"
        }
    }

    fun decodedSecretBytes(): ByteArray = Base64.getDecoder().decode(secret.trim())

    override fun toString(): String =
        "JwtProperties(issuer='$issuer', audience='$audience', " +
            "accessTokenExpiration=$accessTokenExpiration, " +
            "refreshTokenExpiration=$refreshTokenExpiration, secret='[REDACTED]')"

    companion object {
        private const val MIN_SECRET_BYTES = 32
    }
}
