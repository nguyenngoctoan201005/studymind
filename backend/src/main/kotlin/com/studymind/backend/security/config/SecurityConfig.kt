package com.studymind.backend.security.config

import com.nimbusds.jose.jwk.source.ImmutableSecret
import com.nimbusds.jose.proc.SecurityContext
import com.studymind.backend.security.handler.AccessDeniedHandlerImpl
import com.studymind.backend.security.handler.AuthenticationEntryPointImpl
import com.studymind.backend.security.jwt.JwtAuthenticationConverter
import com.studymind.backend.security.jwt.JwtService
import com.studymind.backend.user.enums.UserRole
import jakarta.servlet.DispatcherType
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import java.time.Clock
import java.time.Duration
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties::class)
class SecurityConfig(
    private val jwtProperties: JwtProperties,
    private val authenticationEntryPoint: AuthenticationEntryPointImpl,
    private val accessDeniedHandler: AccessDeniedHandlerImpl,
    private val jwtAuthenticationConverter: JwtAuthenticationConverter,
    @Value("\${app.security.cors.allowed-origins:}")
    private val corsAllowedOriginsRaw: String,
    @Value("\${springdoc.swagger-ui.enabled:false}")
    private val swaggerUiEnabled: Boolean
) {
    @Bean
    fun securityClock(): Clock = Clock.systemUTC()

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder(BCRYPT_STRENGTH)

    @Bean
    fun authenticationManager(
        authenticationConfiguration: AuthenticationConfiguration
    ): AuthenticationManager = authenticationConfiguration.authenticationManager

    @Bean
    fun jwtEncoder(): JwtEncoder {
        val secretKey = SecretKeySpec(jwtProperties.decodedSecretBytes(), HMAC_SHA256_ALGORITHM)
        return NimbusJwtEncoder(ImmutableSecret<SecurityContext>(secretKey))
    }

    @Bean
    fun jwtDecoder(clock: Clock): JwtDecoder {
        val secretKey = SecretKeySpec(jwtProperties.decodedSecretBytes(), HMAC_SHA256_ALGORITHM)
        val decoder = NimbusJwtDecoder.withSecretKey(secretKey)
            .macAlgorithm(MacAlgorithm.HS256)
            .build()

        val timestampValidator = JwtTimestampValidator(MAX_CLOCK_SKEW).apply {
            setClock(clock)
        }
        val issuerValidator = JwtIssuerValidator(jwtProperties.issuer)
        val claimsValidator = AccessTokenClaimsValidator(jwtProperties, clock, MAX_CLOCK_SKEW)

        decoder.setJwtValidator(
            DelegatingOAuth2TokenValidator(
                timestampValidator,
                issuerValidator,
                claimsValidator
            )
        )
        return decoder
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val allowedOrigins = corsAllowedOriginsRaw
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        require(allowedOrigins.none { it == "*" }) {
            "Wildcard '*' is not allowed in app.security.cors.allowed-origins"
        }

        val config = CorsConfiguration().apply {
            this.allowedOrigins = allowedOrigins
            allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            allowedHeaders = listOf("Authorization", "Content-Type", "Accept")
            allowCredentials = false
            maxAge = 3600L
        }

        return UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/api/**", config)
        }
    }

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        jwtDecoder: JwtDecoder,
        corsConfigurationSource: CorsConfigurationSource
    ): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .cors { it.configurationSource(corsConfigurationSource) }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .exceptionHandling {
                it.authenticationEntryPoint(authenticationEntryPoint)
                it.accessDeniedHandler(accessDeniedHandler)
            }
            .authorizeHttpRequests { auth ->
                auth
                    .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/auth/register",
                        "/api/v1/auth/login",
                        "/api/v1/auth/refresh",
                        "/api/v1/auth/logout"
                    ).permitAll()
                    .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                    .requestMatchers("/actuator/**").hasRole("ADMIN")

                if (swaggerUiEnabled) {
                    auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                }

                auth
                    .requestMatchers("/api/v1/admin/**", "/api/admin/**").hasRole("ADMIN")
                    .anyRequest().authenticated()
            }
            .oauth2ResourceServer { oauth2 ->
                oauth2.jwt { jwt ->
                    jwt.decoder(jwtDecoder)
                    jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)
                }
                oauth2.authenticationEntryPoint(authenticationEntryPoint)
                oauth2.accessDeniedHandler(accessDeniedHandler)
            }

        return http.build()
    }

    companion object {
        const val BCRYPT_STRENGTH = 12
        const val HMAC_SHA256_ALGORITHM = "HmacSHA256"
        val MAX_CLOCK_SKEW: Duration = Duration.ofSeconds(30)
    }
}

internal class AccessTokenClaimsValidator(
    private val jwtProperties: JwtProperties,
    private val clock: Clock,
    private val maxClockSkew: Duration
) : OAuth2TokenValidator<Jwt> {
    override fun validate(token: Jwt): OAuth2TokenValidatorResult {
        val audiences = token.audience
        if (audiences.isNullOrEmpty() || !audiences.contains(jwtProperties.audience)) {
            return failure("Invalid token audience")
        }

        val issuedAt = token.issuedAt
            ?: return failure("Token issuedAt (iat) claim is required")
        val expiresAt = token.expiresAt
            ?: return failure("Token expiresAt (exp) claim is required")

        val now = clock.instant()
        if (issuedAt.isAfter(now.plus(maxClockSkew))) {
            return failure("Token issuedAt (iat) is in the future")
        }
        if (!expiresAt.isAfter(issuedAt)) {
            return failure("Token expiration must be after issuedAt")
        }
        val lifetime = Duration.between(issuedAt, expiresAt)
        if (lifetime > jwtProperties.accessTokenExpiration) {
            return failure("Token lifetime exceeds configured access token expiration")
        }

        val subject = token.subject
        if (subject.isNullOrBlank() || runCatching { UUID.fromString(subject) }.isFailure) {
            return failure("Token subject (sub) must be a valid UUID")
        }

        val jti = token.id
        if (jti.isNullOrBlank()) {
            return failure("Token identifier (jti) is required")
        }

        val tokenType = token.getClaimAsString(JwtService.CLAIM_TOKEN_TYPE)
        if (tokenType != JwtService.TOKEN_TYPE_ACCESS) {
            return failure("Invalid token_type claim")
        }

        val role = token.getClaimAsString(JwtService.CLAIM_ROLE)
        if (role.isNullOrBlank() || UserRole.entries.none { it.name == role }) {
            return failure("Invalid role claim")
        }

        return OAuth2TokenValidatorResult.success()
    }

    private fun failure(description: String): OAuth2TokenValidatorResult =
        OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", description, null))
}
