package com.studymind.backend.security.jwt

import com.studymind.backend.security.service.CustomUserDetailsService
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class JwtAuthenticationConverter(
    private val userDetailsService: CustomUserDetailsService
) : Converter<Jwt, AbstractAuthenticationToken> {
    override fun convert(jwt: Jwt): AbstractAuthenticationToken {
        val userId = parseUserId(jwt.subject)
        val securityUser = userDetailsService.findUserById(userId)
            ?: throw InvalidBearerTokenException("User account does not exist")

        if (!securityUser.isEnabled) {
            throw InvalidBearerTokenException("User account is inactive")
        }

        return UsernamePasswordAuthenticationToken(
            securityUser,
            jwt,
            securityUser.authorities
        )
    }

    private fun parseUserId(subject: String?): UUID {
        if (subject.isNullOrBlank()) {
            throw InvalidBearerTokenException("Token subject is missing")
        }
        return try {
            UUID.fromString(subject)
        } catch (ex: IllegalArgumentException) {
            throw InvalidBearerTokenException("Token subject is not a valid UUID", ex)
        }
    }
}
