package com.studymind.backend.security.jwt

import com.studymind.backend.security.config.JwtProperties
import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.user.enums.UserRole
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.util.UUID

@Service
class JwtService(
    private val jwtEncoder: JwtEncoder,
    private val jwtDecoder: JwtDecoder,
    private val jwtProperties: JwtProperties,
    private val clock: Clock
) {
    fun generateAccessToken(user: SecurityUser): String =
        generateAccessToken(user.id, user.role)

    fun generateAccessToken(userId: UUID, role: UserRole): String {
        val now = clock.instant()
        val expiresAt = now.plus(jwtProperties.accessTokenExpiration)

        val header = JwsHeader.with(MacAlgorithm.HS256)
            .type("JWT")
            .build()

        val claims = JwtClaimsSet.builder()
            .issuer(jwtProperties.issuer)
            .audience(listOf(jwtProperties.audience))
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(expiresAt)
            .id(UUID.randomUUID().toString())
            .claim(CLAIM_ROLE, role.name)
            .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
            .build()

        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).tokenValue
    }

    fun decodeAndValidate(token: String): Jwt = jwtDecoder.decode(token)

    fun accessTokenExpiration(): Duration = jwtProperties.accessTokenExpiration

    fun refreshTokenExpiration(): Duration = jwtProperties.refreshTokenExpiration

    companion object {
        const val CLAIM_ROLE = "role"
        const val CLAIM_TOKEN_TYPE = "token_type"
        const val TOKEN_TYPE_ACCESS = "access"
    }
}
