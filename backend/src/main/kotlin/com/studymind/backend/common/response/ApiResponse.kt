package com.studymind.backend.common.response

import com.fasterxml.jackson.annotation.JsonInclude
import java.time.Instant

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ApiResponse<T>(
    val success: Boolean = true,
    val message: String,
    val data: T? = null,
    val timestamp: Instant = Instant.now()
) {
    companion object {
        fun <T> success(
            data: T? = null,
            message: String = "Success"
        ): ApiResponse<T> = ApiResponse(
            success = true,
            message = message,
            data = data
        )

        fun ok(message: String = "Success"): ApiResponse<Unit> = ApiResponse(
            success = true,
            message = message,
            data = null
        )
    }
}
