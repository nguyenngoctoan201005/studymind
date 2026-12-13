package com.example.studymind_frontend.feature.document.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.PageResponseDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * Retrofit contract for Backend DocumentController (/api/v1/documents).
 */
interface DocumentApi {

    @Multipart
    @POST("documents")
    suspend fun uploadDocument(
        @Part file: MultipartBody.Part,
        @Part("title") title: RequestBody? = null
    ): Response<ApiResponseDto<DocumentResponseDto>>

    @GET("documents")
    suspend fun listDocuments(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
        @Query("keyword") keyword: String? = null,
        @Query("status") status: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("uncategorized") uncategorized: Boolean = false,
        @Query("sort") sort: String = "createdAt,desc"
    ): Response<ApiResponseDto<PageResponseDto<DocumentResponseDto>>>

    @GET("documents/{id}")
    suspend fun getDocumentDetail(
        @Path("id") id: String
    ): Response<ApiResponseDto<DocumentResponseDto>>

    @GET("documents/{id}/pages")
    suspend fun getDocumentPages(
        @Path("id") id: String
    ): Response<ApiResponseDto<DocumentPagesResponseDto>>

    @PATCH("documents/{id}")
    suspend fun updateDocument(
        @Path("id") id: String,
        @Body request: UpdateDocumentRequestDto
    ): Response<ApiResponseDto<DocumentResponseDto>>

    @PATCH("documents/{id}/subject")
    suspend fun assignDocumentSubject(
        @Path("id") id: String,
        @Body request: AssignDocumentSubjectRequestDto
    ): Response<ApiResponseDto<DocumentResponseDto>>

    @PATCH("documents/{id}/reading-progress")
    suspend fun updateReadingProgress(
        @Path("id") id: String,
        @Body request: UpdateReadingProgressRequestDto
    ): Response<ApiResponseDto<DocumentResponseDto>>

    @GET("documents/{id}/status")
    suspend fun getDocumentStatus(
        @Path("id") id: String
    ): Response<ApiResponseDto<DocumentStatusResponseDto>>

    @POST("documents/{id}/process")
    suspend fun processDocument(
        @Path("id") id: String
    ): Response<ApiResponseDto<DocumentProcessingResponseDto>>

    @POST("documents/{id}/retry")
    suspend fun retryDocumentProcessing(
        @Path("id") id: String
    ): Response<ApiResponseDto<DocumentProcessingResponseDto>>

    @DELETE("documents/{id}")
    suspend fun deleteDocument(
        @Path("id") id: String
    ): Response<Unit>

    @Streaming
    @GET("documents/{id}/preview")
    suspend fun previewDocument(
        @Path("id") id: String,
        @Header("Accept") accept: String = "application/pdf",
        @Header("Range") range: String? = null
    ): Response<ResponseBody>

    @Streaming
    @GET("documents/{id}/download")
    suspend fun downloadDocument(
        @Path("id") id: String,
        @Header("Accept") accept: String = "*/*"
    ): Response<ResponseBody>
}
