package com.example.studymind_frontend.feature.document.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class CreateDocumentSummaryRequestDto(
    val summaryType: String,
    val regenerate: Boolean = false
)

@Serializable
data class DocumentSummaryResponseDto(
    val id: String,
    val documentId: String,
    val summaryType: String,
    val content: String,
    val modelName: String,
    val processingVersion: Int,
    val stale: Boolean,
    val createdAt: String,
    val updatedAt: String
)

/**
 * Read/Delete summary endpoints bound to @DefaultRetrofit (fast DB operations).
 */
interface DocumentSummaryApi {

    @GET("documents/{id}/summary")
    suspend fun getSummary(
        @Path("id") documentId: String,
        @Query("summaryType") summaryType: String
    ): Response<ApiResponseDto<DocumentSummaryResponseDto>>

    @DELETE("documents/{id}/summary")
    suspend fun deleteSummary(
        @Path("id") documentId: String,
        @Query("summaryType") summaryType: String? = null
    ): Response<Unit>
}

/**
 * Long-running AI summary generation endpoint bound to @AiRetrofit
 * (240s readTimeout, 300s callTimeout, retryOnConnectionFailure = false).
 */
interface DocumentSummaryAiApi {

    @POST("documents/{id}/summary")
    suspend fun generateSummary(
        @Path("id") documentId: String,
        @Body request: CreateDocumentSummaryRequestDto
    ): Response<ApiResponseDto<DocumentSummaryResponseDto>>
}
