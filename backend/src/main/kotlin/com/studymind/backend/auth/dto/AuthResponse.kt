package com.studymind.backend.auth.dto

class AuthResponse(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String = "Bearer",
    val expiresIn: Long
) {
    override fun toString(): String =
        "AuthResponse(tokenType='$tokenType', expiresIn=$expiresIn, accessToken='[REDACTED]', refreshToken='[REDACTED]')"
}
