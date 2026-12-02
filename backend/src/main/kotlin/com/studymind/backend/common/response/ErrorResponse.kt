package com.studymind.backend.common.response

import com.fasterxml.jackson.annotation.JsonInclude
import com.studymind.backend.common.exception.ErrorCode
import java.time.Instant

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ErrorResponse(
    val success: Boolean = false,
    val code: String,
    val message: String,
    val status: Int,
    val path: String,
    val timestamp: Instant = Instant.now(),
    val fieldErrors: Map<String, String>? = null
) {
    companion object {
        fun of(
            errorCode: ErrorCode,
            path: String,
            message: String = errorCode.message,
            fieldErrors: Map<String, String>? = null
        ): ErrorResponse = ErrorResponse(
            success = false,
            code = errorCode.code,
            message = message,
            status = errorCode.httpStatus.value(),
            path = path,
            fieldErrors = fieldErrors?.takeIf { it.isNotEmpty() }
        )
    }
}
