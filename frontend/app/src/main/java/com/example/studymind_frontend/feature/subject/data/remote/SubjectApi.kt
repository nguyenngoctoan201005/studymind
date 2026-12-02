package com.example.studymind_frontend.feature.subject.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.PageResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit contract for Backend SubjectController (/api/v1/subjects).
 */
interface SubjectApi {

    @POST("subjects")
    suspend fun createSubject(
        @Body request: CreateSubjectRequestDto
    ): Response<ApiResponseDto<SubjectResponseDto>>

    @GET("subjects")
    suspend fun listSubjects(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
        @Query("keyword") keyword: String? = null,
        @Query("sort") sort: String = "name,asc"
    ): Response<ApiResponseDto<PageResponseDto<SubjectResponseDto>>>

    @GET("subjects/{id}")
    suspend fun getSubjectDetail(
        @Path("id") id: String
    ): Response<ApiResponseDto<SubjectResponseDto>>

    @PATCH("subjects/{id}")
    suspend fun updateSubject(
        @Path("id") id: String,
        @Body request: UpdateSubjectRequestDto
    ): Response<ApiResponseDto<SubjectResponseDto>>

    @DELETE("subjects/{id}")
    suspend fun deleteSubject(
        @Path("id") id: String
    ): Response<Unit>
}
