package com.studymind.backend.security.handler

import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

@Component
class AccessDeniedHandlerImpl(
    private val objectMapper: ObjectMapper
) : AccessDeniedHandler {
    private val log = LoggerFactory.getLogger(AccessDeniedHandlerImpl::class.java)

    override fun handle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        accessDeniedException: AccessDeniedException
    ) {
        log.warn("Forbidden request to {}", request.requestURI)

        val errorCode = ErrorCode.FORBIDDEN
        response.status = errorCode.httpStatus.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.characterEncoding = Charsets.UTF_8.name()

        val body = ErrorResponse.of(errorCode = errorCode, path = request.requestURI)
        objectMapper.writeValue(response.writer, body)
    }
}
