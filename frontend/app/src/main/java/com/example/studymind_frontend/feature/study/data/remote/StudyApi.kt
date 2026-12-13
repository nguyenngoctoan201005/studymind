package com.example.studymind_frontend.feature.study.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface StudyApi {
    @GET("study/dashboard")
    suspend fun getDashboard(
        @Query("zoneId") zoneId: String? = null
    ): Response<ApiResponseDto<StudyDashboardResponseDto>>
}
