package com.studymind.backend.auth.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

class RefreshTokenRequest(
    @field:NotBlank(message = "Refresh token must not be blank")
    @field:Size(max = 512, message = "Refresh token is too long")
    val refreshToken: String
) {
    override fun toString(): String = "RefreshTokenRequest(refreshToken='[REDACTED]')"
}
