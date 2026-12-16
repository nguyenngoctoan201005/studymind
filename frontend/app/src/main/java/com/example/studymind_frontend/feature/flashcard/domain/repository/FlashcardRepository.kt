package com.example.studymind_frontend.feature.flashcard.domain.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.flashcard.domain.model.CreatedMessageFlashcards
import com.example.studymind_frontend.feature.flashcard.domain.model.DueFlashcardsQueue
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckDetail
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckSummary
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardItem
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardReviewRating

interface FlashcardRepository {
    suspend fun listDecks(
        documentId: String? = null,
        subjectId: String? = null,
        page: Int = 0,
        size: Int = 50
    ): AppResult<List<FlashcardDeckSummary>>

    suspend fun getDeckDetail(deckId: String): AppResult<FlashcardDeckDetail>

    suspend fun createDeck(
        title: String,
        description: String? = null,
        documentId: String? = null,
        subjectId: String? = null
    ): AppResult<FlashcardDeckDetail>

    suspend fun updateDeck(
        deckId: String,
        title: String? = null,
        description: String? = null
    ): AppResult<FlashcardDeckDetail>

    suspend fun generateDeck(
        documentId: String? = null,
        subjectId: String? = null,
        title: String? = null,
        cardCount: Int = 10,
        pageFrom: Int? = null,
        pageTo: Int? = null
    ): AppResult<FlashcardDeckDetail>

    suspend fun createFromMessage(
        messageId: String,
        deckId: String? = null,
        maxCards: Int = 2
    ): AppResult<CreatedMessageFlashcards>

    suspend fun deleteDeck(deckId: String): AppResult<Unit>

    suspend fun addCard(
        deckId: String,
        frontText: String,
        backText: String,
        hint: String? = null,
        sourceDocumentId: String? = null,
        sourcePageNumber: Int? = null
    ): AppResult<FlashcardItem>

    suspend fun updateCard(
        cardId: String,
        frontText: String,
        backText: String,
        hint: String?
    ): AppResult<FlashcardItem>

    suspend fun deleteCard(cardId: String): AppResult<Unit>

    suspend fun getDueCards(
        deckId: String? = null,
        subjectId: String? = null,
        documentId: String? = null,
        limit: Int = 30
    ): AppResult<DueFlashcardsQueue>

    suspend fun reviewCard(
        cardId: String,
        rating: FlashcardReviewRating
    ): AppResult<FlashcardItem>
}
