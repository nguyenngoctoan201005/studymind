package com.example.studymind_frontend.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiErrorMapperTest {

    @Test
    fun `maps backend validation error preserving fieldErrors`() {
        val error = AppError.Api(
            httpStatus = 400,
            errorCode = ApiErrorCode.fromCode("COMMON_400_VALIDATION"),
            rawCode = "COMMON_400_VALIDATION",
            rawMessage = "Validation failed",
            fieldErrors = mapOf("email" to "Invalid email", "password" to "Too short")
        )

        val uiError = UiErrorMapper.map(error)

        assertEquals(ApiErrorCode.VALIDATION_ERROR, uiError.errorCode)
        assertEquals(2, uiError.fieldErrors.size)
        assertEquals("Invalid email", uiError.fieldErrors["email"])
        assertFalse(uiError.requiresSessionReset)
    }

    @Test
    fun `maps indeterminate AI timeout distinctly from regular timeout`() {
        val aiTimeout = UiErrorMapper.map(AppError.Timeout(isIndeterminateState = true))
        val regularTimeout = UiErrorMapper.map(AppError.Timeout(isIndeterminateState = false))

        assertTrue(aiTimeout.isIndeterminateTimeout)
        assertTrue(aiTimeout.isRetryable)
        assertFalse(regularTimeout.isIndeterminateTimeout)
    }

    @Test
    fun `maps 401 token expired to requiresSessionReset`() {
        val uiError = UiErrorMapper.map(
            AppError.Api(
                httpStatus = 401,
                errorCode = ApiErrorCode.fromCode("AUTH_401_TOKEN_EXPIRED"),
                rawCode = "AUTH_401_TOKEN_EXPIRED",
                rawMessage = "Token has expired"
            )
        )

        assertTrue(uiError.requiresSessionReset)
        assertFalse(uiError.isRetryable)
    }

    @Test
    fun `maps 503 AI and vector errors as retryable`() {
        val llmError = UiErrorMapper.map(
            AppError.Api(
                httpStatus = 503,
                errorCode = ApiErrorCode.fromCode("AI_503_LLM"),
                rawCode = "AI_503_LLM",
                rawMessage = "Unavailable"
            )
        )
        val vectorError = UiErrorMapper.map(
            AppError.Api(
                httpStatus = 503,
                errorCode = ApiErrorCode.fromCode("VECTOR_503"),
                rawCode = "VECTOR_503",
                rawMessage = "Unavailable"
            )
        )

        assertTrue(llmError.isRetryable)
        assertTrue(vectorError.isRetryable)
    }

    @Test
    fun `unknown backend code falls back safely without crashing`() {
        val code = ApiErrorCode.fromCode("FUTURE_999_NEW")
        assertEquals(ApiErrorCode.UNKNOWN, code)
    }
}
