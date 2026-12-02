package com.studymind.backend.security

import com.nimbusds.jose.jwk.source.ImmutableSecret
import com.nimbusds.jose.proc.SecurityContext
import com.studymind.backend.security.config.JwtProperties
import com.studymind.backend.security.config.SecurityConfig
import com.studymind.backend.security.handler.AccessDeniedHandlerImpl
import com.studymind.backend.security.handler.AuthenticationEntryPointImpl
import com.studymind.backend.security.jwt.JwtAuthenticationConverter
import com.studymind.backend.security.jwt.JwtService
import com.studymind.backend.security.service.CustomUserDetailsService
import com.studymind.backend.security.service.RefreshTokenGenerator
import com.studymind.backend.user.enums.UserRole
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.Mockito.mock
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

class JwtAndSecurityUnitTest {

    private val validSecretBase64 = Base64.getEncoder().encodeToString(ByteArray(48) { (it + 1).toByte() })
    private val otherSecretBase64 = Base64.getEncoder().encodeToString(ByteArray(48) { (it + 99).toByte() })

    private fun defaultProperties(secret: String = validSecretBase64) = JwtProperties(
        secret = secret,
        issuer = "studymind",
        audience = "studymind-api",
        accessTokenExpiration = Duration.ofMinutes(15),
        refreshTokenExpiration = Duration.ofDays(7)
    )

    private fun createSecurityConfig(
        props: JwtProperties = defaultProperties(),
        corsOrigins: String = "http://localhost:3000"
    ): SecurityConfig = SecurityConfig(
        jwtProperties = props,
        authenticationEntryPoint = AuthenticationEntryPointImpl(ObjectMapper()),
        accessDeniedHandler = AccessDeniedHandlerImpl(ObjectMapper()),
        jwtAuthenticationConverter = JwtAuthenticationConverter(mock(CustomUserDetailsService::class.java)),
        corsAllowedOriginsRaw = corsOrigins,
        swaggerUiEnabled = false
    )

    @Test
    fun `JwtProperties should fail fast on invalid secret, durations, or blank metadata and never leak secret in toString`() {
        val shortSecret = Base64.getEncoder().encodeToString(ByteArray(16) { 1 })
        assertThrows<IllegalArgumentException> { defaultProperties(secret = shortSecret) }
        assertThrows<IllegalArgumentException> { defaultProperties(secret = "not-valid-base64!!!") }
        assertThrows<IllegalArgumentException> {
            JwtProperties(validSecretBase64, " ", "studymind-api", Duration.ofMinutes(15), Duration.ofDays(7))
        }
        assertThrows<IllegalArgumentException> {
            JwtProperties(validSecretBase64, "studymind", "studymind-api", Duration.ofMinutes(15), Duration.ofMinutes(10))
        }

        val valid = defaultProperties()
        assertFalse(valid.toString().contains(validSecretBase64))
        assertTrue(valid.toString().contains("[REDACTED]"))
    }

    @Test
    fun `JwtService should generate and validate HS256 access token with all required claims`() {
        val baseTime = Instant.parse("2026-12-01T00:00:00Z")
        val clock = Clock.fixed(baseTime, ZoneOffset.UTC)
        val props = defaultProperties()
        val config = createSecurityConfig(props)
        val jwtService = JwtService(config.jwtEncoder(), config.jwtDecoder(clock), props, clock)

        val userId = UUID.randomUUID()
        val token = jwtService.generateAccessToken(userId, UserRole.ADMIN)
        val decoded = jwtService.decodeAndValidate(token)

        assertEquals("studymind", decoded.getClaimAsString("iss"))
        assertEquals(listOf("studymind-api"), decoded.audience)
        assertEquals(userId.toString(), decoded.subject)
        assertEquals(baseTime, decoded.issuedAt)
        assertEquals(baseTime.plus(Duration.ofMinutes(15)), decoded.expiresAt)
        assertNotNull(decoded.id)
        assertEquals("ADMIN", decoded.getClaimAsString(JwtService.CLAIM_ROLE))
        assertEquals("access", decoded.getClaimAsString(JwtService.CLAIM_TOKEN_TYPE))
    }

    @Test
    fun `JwtDecoder should reject expired token, wrong signature, and invalid claims`() {
        val issueTime = Instant.parse("2026-12-01T00:00:00Z")
        val props = defaultProperties()
        val config = createSecurityConfig(props)
        val encoder = config.jwtEncoder()

        // 1. Expired beyond 30s clock skew
        val issuerClock = Clock.fixed(issueTime, ZoneOffset.UTC)
        val jwtService = JwtService(encoder, config.jwtDecoder(issuerClock), props, issuerClock)
        val token = jwtService.generateAccessToken(UUID.randomUUID(), UserRole.USER)

        val withinSkewDecoder = config.jwtDecoder(Clock.fixed(issueTime.plus(Duration.ofMinutes(15)).plusSeconds(20), ZoneOffset.UTC))
        assertNotNull(withinSkewDecoder.decode(token))

        val expiredDecoder = config.jwtDecoder(Clock.fixed(issueTime.plus(Duration.ofMinutes(15)).plusSeconds(45), ZoneOffset.UTC))
        assertThrows<JwtException> { expiredDecoder.decode(token) }

        // 2. Wrong signature
        val otherEncoder = NimbusJwtEncoder(
            ImmutableSecret<SecurityContext>(SecretKeySpec(Base64.getDecoder().decode(otherSecretBase64), "HmacSHA256"))
        )
        val forgedToken = JwtService(otherEncoder, config.jwtDecoder(issuerClock), props, issuerClock)
            .generateAccessToken(UUID.randomUUID(), UserRole.USER)
        assertThrows<JwtException> { config.jwtDecoder(issuerClock).decode(forgedToken) }

        // 3. Wrong token_type claim
        val wrongTypeToken = encoder.encode(
            JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(),
                JwtClaimsSet.builder()
                    .issuer(props.issuer)
                    .audience(listOf(props.audience))
                    .subject(UUID.randomUUID().toString())
                    .issuedAt(issueTime)
                    .expiresAt(issueTime.plus(Duration.ofMinutes(10)))
                    .id(UUID.randomUUID().toString())
                    .claim(JwtService.CLAIM_ROLE, "USER")
                    .claim(JwtService.CLAIM_TOKEN_TYPE, "refresh")
                    .build()
            )
        ).tokenValue
        assertThrows<JwtException> { config.jwtDecoder(issuerClock).decode(wrongTypeToken) }

        // 4. Lifetime exceeds configured accessTokenExpiration (consistency check)
        val inflatedLifetimeToken = encoder.encode(
            JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(),
                JwtClaimsSet.builder()
                    .issuer(props.issuer)
                    .audience(listOf(props.audience))
                    .subject(UUID.randomUUID().toString())
                    .issuedAt(issueTime)
                    .expiresAt(issueTime.plus(Duration.ofHours(2)))
                    .id(UUID.randomUUID().toString())
                    .claim(JwtService.CLAIM_ROLE, "USER")
                    .claim(JwtService.CLAIM_TOKEN_TYPE, "access")
                    .build()
            )
        ).tokenValue
        assertThrows<JwtException> { config.jwtDecoder(issuerClock).decode(inflatedLifetimeToken) }
    }

    @Test
    fun `RefreshTokenGenerator should produce 32-byte URL-safe tokens and SHA-256 hex hashes`() {
        val generator = RefreshTokenGenerator()
        val first = generator.generate()
        val second = generator.generate()

        assertNotEquals(first.rawToken, second.rawToken)
        assertEquals(32, Base64.getUrlDecoder().decode(first.rawToken).size)
        assertEquals(64, first.tokenHash.length)
        assertEquals(first.tokenHash, generator.hash(first.rawToken))
        assertFalse(first.toString().contains(first.rawToken))
    }

    @Test
    fun `PasswordEncoder should use BCrypt strength 12 and SecurityConfig should reject wildcard CORS`() {
        val config = createSecurityConfig()
        val encoder = config.passwordEncoder()

        assertTrue(encoder is BCryptPasswordEncoder)
        val encoded = encoder.encode("StrongPass#2026")!!
        assertTrue(encoded.startsWith("\$2a\$12\$"))
        assertTrue(encoder.matches("StrongPass#2026", encoded))
        assertFalse(encoder.matches("WrongPass", encoded))

        val wildcardConfig = createSecurityConfig(corsOrigins = "*")
        assertThrows<IllegalArgumentException> { wildcardConfig.corsConfigurationSource() }
    }
}
