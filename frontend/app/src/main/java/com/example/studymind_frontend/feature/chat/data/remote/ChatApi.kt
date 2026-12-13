package com.example.studymind_frontend.feature.chat.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.PageResponseDto
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * Standard conversation & message CRUD/query endpoints bound to @DefaultRetrofit.
 */
interface ChatApi {

    @POST("conversations")
    suspend fun createConversation(
        @Body request: CreateChatSessionRequestDto
    ): Response<ApiResponseDto<ChatSessionResponseDto>>

    @GET("conversations")
    suspend fun listConversations(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
        @Query("keyword") keyword: String? = null,
        @Query("documentId") documentId: String? = null,
        @Query("sort") sort: String = "updatedAt,desc"
    ): Response<ApiResponseDto<PageResponseDto<ChatSessionResponseDto>>>

    @GET("conversations/{id}")
    suspend fun getConversationDetail(
        @Path("id") conversationId: String
    ): Response<ApiResponseDto<ChatSessionResponseDto>>

    @PATCH("conversations/{id}")
    suspend fun updateConversation(
        @Path("id") conversationId: String,
        @Body request: UpdateChatSessionRequestDto
    ): Response<ApiResponseDto<ChatSessionResponseDto>>

    @DELETE("conversations/{id}")
    suspend fun deleteConversation(
        @Path("id") conversationId: String
    ): Response<Unit>

    @GET("conversations/{id}/documents")
    suspend fun getConversationDocuments(
        @Path("id") conversationId: String
    ): Response<ApiResponseDto<List<ConversationDocumentSummaryDto>>>

    @PUT("conversations/{id}/documents")
    suspend fun updateConversationDocuments(
        @Path("id") conversationId: String,
        @Body request: UpdateConversationDocumentsRequestDto
    ): Response<ApiResponseDto<List<ConversationDocumentSummaryDto>>>

    @GET("conversations/{id}/messages")
    suspend fun listMessages(
        @Path("id") conversationId: String,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20,
        @Query("sort") sort: String = "messageOrder,desc"
    ): Response<ApiResponseDto<PageResponseDto<ChatMessageResponseDto>>>

    @GET("messages/{id}")
    suspend fun getMessageDetail(
        @Path("id") messageId: String
    ): Response<ApiResponseDto<ChatMessageResponseDto>>

    @GET("messages/{id}/sources")
    suspend fun getMessageSources(
        @Path("id") messageId: String
    ): Response<ApiResponseDto<List<MessageSourceResponseDto>>>
}

/**
 * Long-running RAG answer generation endpoints bound to @AiRetrofit
 * (240s readTimeout, 300s callTimeout, retryOnConnectionFailure = false).
 */
interface ChatAiApi {

    @POST("conversations/{id}/messages")
    suspend fun sendMessage(
        @Path("id") conversationId: String,
        @Body request: AskQuestionRequestDto
    ): Response<ApiResponseDto<ChatMessageResponseDto>>

    @Streaming
    @Headers("Accept: text/event-stream")
    @POST("conversations/{id}/messages/stream")
    suspend fun streamMessage(
        @Path("id") conversationId: String,
        @Body request: AskQuestionRequestDto
    ): Response<ResponseBody>

    @POST("messages/{id}/regenerate")
    suspend fun regenerateMessage(
        @Path("id") messageId: String
    ): Response<ApiResponseDto<ChatMessageResponseDto>>
}
