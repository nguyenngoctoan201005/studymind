package com.example.studymind_frontend.feature.flashcard.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.PageResponseDto
import retrofit2.Response
import retrofit2.http.*

interface FlashcardApi {
    @GET("flashcards/decks")
    suspend fun listDecks(
        @Query("documentId") documentId: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 50
    ): Response<ApiResponseDto<PageResponseDto<FlashcardDeckSummaryResponseDto>>>

    @GET("flashcards/decks/{deckId}")
    suspend fun getDeckDetail(
        @Path("deckId") deckId: String
    ): Response<ApiResponseDto<FlashcardDeckDetailResponseDto>>

    @POST("flashcards/decks")
    suspend fun createDeck(
        @Body request: CreateFlashcardDeckRequestDto
    ): Response<ApiResponseDto<FlashcardDeckDetailResponseDto>>

    @PATCH("flashcards/decks/{deckId}")
    suspend fun updateDeck(
        @Path("deckId") deckId: String,
        @Body request: UpdateFlashcardDeckRequestDto
    ): Response<ApiResponseDto<FlashcardDeckDetailResponseDto>>

    @DELETE("flashcards/decks/{deckId}")
    suspend fun deleteDeck(
        @Path("deckId") deckId: String
    ): Response<Unit>

    @POST("flashcards/decks/{deckId}/cards")
    suspend fun addCard(
        @Path("deckId") deckId: String,
        @Body request: CreateFlashcardRequestDto
    ): Response<ApiResponseDto<FlashcardResponseDto>>

    @PATCH("flashcards/cards/{cardId}")
    suspend fun updateCard(
        @Path("cardId") cardId: String,
        @Body request: UpdateFlashcardRequestDto
    ): Response<ApiResponseDto<FlashcardResponseDto>>

    @DELETE("flashcards/cards/{cardId}")
    suspend fun deleteCard(
        @Path("cardId") cardId: String
    ): Response<Unit>

    @GET("flashcards/due")
    suspend fun getDueCards(
        @Query("deckId") deckId: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("documentId") documentId: String? = null,
        @Query("limit") limit: Int = 30
    ): Response<ApiResponseDto<DueFlashcardsResponseDto>>

    @POST("flashcards/cards/{cardId}/review")
    suspend fun reviewCard(
        @Path("cardId") cardId: String,
        @Body request: ReviewFlashcardRequestDto
    ): Response<ApiResponseDto<FlashcardResponseDto>>
}

interface FlashcardAiApi {
    @POST("flashcards/decks/generate")
    suspend fun generateDeck(
        @Body request: GenerateFlashcardDeckRequestDto
    ): Response<ApiResponseDto<FlashcardDeckDetailResponseDto>>

    @POST("flashcards/from-message")
    suspend fun createFromMessage(
        @Body request: CreateFlashcardsFromMessageRequestDto
    ): Response<ApiResponseDto<CreateFromMessageResponseDto>>
}
