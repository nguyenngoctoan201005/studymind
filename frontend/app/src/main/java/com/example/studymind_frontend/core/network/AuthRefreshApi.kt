package com.example.studymind_frontend.core.network

import kotlinx.serialization.Serializable
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.POST

@Serializable
data class RefreshTokenRequestDto(
    val refreshToken: String
) {
    override fun toString(): String = "RefreshTokenRequestDto(refreshToken='[REDACTED]')"
}

@Serializable
data class AuthTokensResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String = "Bearer",
    val expiresIn: Long = 900L
) {
    override fun toString(): String =
        "AuthTokensResponseDto(tokenType='$tokenType', expiresIn=$expiresIn, accessToken='[REDACTED]', refreshToken='[REDACTED]')"
}

/**
 * Dedicated Retrofit API bound to the unauthenticated Refresh client.
 * Kept isolated from feature APIs to avoid circular Hilt dependencies and auth loops.
 */
interface AuthRefreshApi {
    @POST("auth/refresh")
    fun refresh(@Body request: RefreshTokenRequestDto): Call<ApiResponseDto<AuthTokensResponseDto>>
}
