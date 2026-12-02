package com.studymind.backend.security.handler

import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

@Component
class AuthenticationEntryPointImpl(
    private val objectMapper: ObjectMapper
) : AuthenticationEntryPoint {
    private val log = LoggerFactory.getLogger(AuthenticationEntryPointImpl::class.java)

    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authException: AuthenticationException
    ) {
        val errorCode = resolveErrorCode(authException)
        log.warn("Unauthorized request to {} [{}]", request.requestURI, errorCode.code)

        response.status = errorCode.httpStatus.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.characterEncoding = Charsets.UTF_8.name()

        val body = ErrorResponse.of(errorCode = errorCode, path = request.requestURI)
        objectMapper.writeValue(response.writer, body)
    }

    private fun resolveErrorCode(ex: AuthenticationException): ErrorCode {
        val msg = ex.message.orEmpty().lowercase()
        return when {
            msg.contains("expired") -> ErrorCode.TOKEN_EXPIRED
            msg.contains("inactive") -> ErrorCode.ACCOUNT_INACTIVE
            msg.contains("invalid") || msg.contains("jwt") || msg.contains("token") -> ErrorCode.TOKEN_INVALID
            else -> ErrorCode.UNAUTHORIZED
        }
    }
}
