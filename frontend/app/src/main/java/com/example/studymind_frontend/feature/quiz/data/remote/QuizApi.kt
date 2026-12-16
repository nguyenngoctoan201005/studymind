package com.example.studymind_frontend.feature.quiz.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.PageResponseDto
import retrofit2.Response
import retrofit2.http.*

interface QuizApi {
    @GET("quizzes")
    suspend fun listQuizzes(
        @Query("documentId") documentId: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 50
    ): Response<ApiResponseDto<PageResponseDto<QuizSummaryResponseDto>>>

    @GET("quizzes/{id}")
    suspend fun getQuizDetail(
        @Path("id") quizId: String
    ): Response<ApiResponseDto<QuizDetailResponseDto>>

    @POST("quizzes/{id}/questions/{questionId}/check")
    suspend fun checkQuestionAnswer(
        @Path("id") quizId: String,
        @Path("questionId") questionId: String,
        @Body request: CheckQuizAnswerRequestDto
    ): Response<ApiResponseDto<QuizQuestionCheckResponseDto>>

    @DELETE("quizzes/{id}")
    suspend fun deleteQuiz(
        @Path("id") quizId: String
    ): Response<Unit>

    @POST("quizzes/{id}/attempts")
    suspend fun startAttempt(
        @Path("id") quizId: String
    ): Response<ApiResponseDto<QuizAttemptSummaryResponseDto>>

    @GET("quizzes/{id}/attempts")
    suspend fun listQuizAttempts(
        @Path("id") quizId: String
    ): Response<ApiResponseDto<List<QuizAttemptSummaryResponseDto>>>

    @POST("quizzes/attempts/{attemptId}/submit")
    suspend fun submitAttempt(
        @Path("attemptId") attemptId: String,
        @Body request: SubmitQuizAttemptRequestDto
    ): Response<ApiResponseDto<QuizAttemptResultResponseDto>>

    @GET("quizzes/attempts/{attemptId}")
    suspend fun getAttemptResult(
        @Path("attemptId") attemptId: String
    ): Response<ApiResponseDto<QuizAttemptResultResponseDto>>

    @GET("quizzes/wrong-questions")
    suspend fun listWrongQuestions(
        @Query("documentId") documentId: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("limit") limit: Int = 30
    ): Response<ApiResponseDto<List<WrongQuestionResponseDto>>>

    @POST("quizzes/wrong-questions/practice")
    suspend fun createWrongPracticeQuiz(
        @Body request: CreateWrongPracticeQuizRequestDto
    ): Response<ApiResponseDto<QuizDetailResponseDto>>
}

interface QuizAiApi {
    @POST("quizzes/generate")
    suspend fun generateQuiz(
        @Body request: GenerateQuizRequestDto
    ): Response<ApiResponseDto<QuizDetailResponseDto>>
}
