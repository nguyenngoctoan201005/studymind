package com.example.studymind_frontend.feature.auth.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.AuthTokensResponseDto
import com.example.studymind_frontend.core.network.RefreshTokenRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Retrofit contract for Backend AuthController (/api/v1/auth).
 * Refresh endpoint is isolated in [com.example.studymind_frontend.core.network.AuthRefreshApi]
 * to avoid circular DI with OkHttp TokenAuthenticator.
 */
interface AuthApi {

    @POST("auth/register")
    suspend fun register(
        @Body request: RegisterRequestDto
    ): Response<ApiResponseDto<UserResponseDto>>

    @POST("auth/login")
    suspend fun login(
        @Body request: LoginRequestDto
    ): Response<ApiResponseDto<AuthTokensResponseDto>>

    @POST("auth/logout")
    suspend fun logout(
        @Body request: RefreshTokenRequestDto
    ): Response<Unit>

    @POST("auth/change-password")
    suspend fun changePassword(
        @Body request: ChangePasswordRequestDto
    ): Response<Unit>
}
