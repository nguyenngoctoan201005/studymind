package com.example.studymind_frontend.feature.auth.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH

/**
 * Retrofit contract for Backend UserController (/api/v1/users).
 */
interface UserApi {

    @GET("users/me")
    suspend fun getProfile(): Response<ApiResponseDto<UserResponseDto>>

    @PATCH("users/me")
    suspend fun updateProfile(
        @Body request: UpdateProfileRequestDto
    ): Response<ApiResponseDto<UserResponseDto>>
}
