package com.example.studymind_frontend.feature.flashcard.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.feature.flashcard.data.remote.*
import com.example.studymind_frontend.feature.flashcard.domain.model.*
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FlashcardRepositoryImpl @Inject constructor(
    private val flashcardApi: FlashcardApi,
    private val flashcardAiApi: FlashcardAiApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : FlashcardRepository {

    override suspend fun listDecks(
        documentId: String?,
        subjectId: String?,
        page: Int,
        size: Int
    ): AppResult<List<FlashcardDeckSummary>> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.listDecks(documentId, subjectId, page, size)
        }.map { pageDto -> pageDto.content.map { it.toDomain() } }
    }

    override suspend fun getDeckDetail(deckId: String): AppResult<FlashcardDeckDetail> =
        withContext(dispatchers.io) {
            safeApiCall(json) { flashcardApi.getDeckDetail(deckId) }.map { it.toDomain() }
        }

    override suspend fun createDeck(
        title: String,
        description: String?,
        documentId: String?,
        subjectId: String?
    ): AppResult<FlashcardDeckDetail> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.createDeck(
                CreateFlashcardDeckRequestDto(
                    title = title.trim(),
                    description = description?.trim()?.ifEmpty { null },
                    documentId = documentId,
                    subjectId = subjectId
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun updateDeck(
        deckId: String,
        title: String?,
        description: String?
    ): AppResult<FlashcardDeckDetail> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.updateDeck(
                deckId = deckId,
                request = UpdateFlashcardDeckRequestDto(
                    title = title?.trim(),
                    description = description?.trim()
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun generateDeck(
        documentId: String?,
        subjectId: String?,
        title: String?,
        cardCount: Int,
        pageFrom: Int?,
        pageTo: Int?
    ): AppResult<FlashcardDeckDetail> = withContext(dispatchers.io) {
        safeApiCall(json = json, indeterminateOnTimeout = true) {
            flashcardAiApi.generateDeck(
                GenerateFlashcardDeckRequestDto(
                    documentId = documentId,
                    subjectId = subjectId,
                    title = title?.trim()?.ifEmpty { null },
                    cardCount = cardCount,
                    pageFrom = pageFrom,
                    pageTo = pageTo
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun createFromMessage(
        messageId: String,
        deckId: String?,
        maxCards: Int
    ): AppResult<CreatedMessageFlashcards> = withContext(dispatchers.io) {
        safeApiCall(json = json, indeterminateOnTimeout = true) {
            flashcardAiApi.createFromMessage(
                CreateFlashcardsFromMessageRequestDto(
                    messageId = messageId,
                    deckId = deckId,
                    maxCards = maxCards
                )
            )
        }.map { dto ->
            CreatedMessageFlashcards(
                deckId = dto.deckId,
                deckTitle = dto.deckTitle,
                createdCards = dto.createdCards.map { it.toDomain() }
            )
        }
    }

    override suspend fun deleteDeck(deckId: String): AppResult<Unit> = withContext(dispatchers.io) {
        safeEmptyApiCall(json) { flashcardApi.deleteDeck(deckId) }
    }

    override suspend fun addCard(
        deckId: String,
        frontText: String,
        backText: String,
        hint: String?,
        sourceDocumentId: String?,
        sourcePageNumber: Int?
    ): AppResult<FlashcardItem> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.addCard(
                deckId = deckId,
                request = CreateFlashcardRequestDto(
                    frontText = frontText.trim(),
                    backText = backText.trim(),
                    hint = hint?.trim()?.ifEmpty { null },
                    sourceDocumentId = sourceDocumentId,
                    sourcePageNumber = sourcePageNumber
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun updateCard(
        cardId: String,
        frontText: String,
        backText: String,
        hint: String?
    ): AppResult<FlashcardItem> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.updateCard(
                cardId = cardId,
                request = UpdateFlashcardRequestDto(
                    frontText = frontText.trim(),
                    backText = backText.trim(),
                    hint = hint?.trim() ?: ""
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteCard(cardId: String): AppResult<Unit> = withContext(dispatchers.io) {
        safeEmptyApiCall(json) { flashcardApi.deleteCard(cardId) }
    }

    override suspend fun getDueCards(
        deckId: String?,
        subjectId: String?,
        documentId: String?,
        limit: Int
    ): AppResult<DueFlashcardsQueue> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.getDueCards(deckId, subjectId, documentId, limit)
        }.map { dto ->
            DueFlashcardsQueue(
                totalDueCount = dto.totalDueCount,
                cards = dto.cards.map { it.toDomain() }
            )
        }
    }

    override suspend fun reviewCard(
        cardId: String,
        rating: FlashcardReviewRating
    ): AppResult<FlashcardItem> = withContext(dispatchers.io) {
        safeApiCall(json) {
            flashcardApi.reviewCard(cardId, ReviewFlashcardRequestDto(rating = rating.apiValue))
        }.map { it.toDomain() }
    }
}

internal fun FlashcardDeckSummaryResponseDto.toDomain(): FlashcardDeckSummary = FlashcardDeckSummary(
    id = id,
    title = title,
    description = description,
    subjectId = subjectId,
    subjectName = subjectName,
    documentId = documentId,
    documentTitle = documentTitle,
    totalCards = totalCards,
    dueCards = dueCards,
    masteredCards = masteredCards,
    createdAt = createdAt,
    updatedAt = updatedAt
)

internal fun FlashcardResponseDto.toDomain(): FlashcardItem = FlashcardItem(
    id = id,
    deckId = deckId,
    deckTitle = deckTitle,
    frontText = frontText,
    backText = backText,
    hint = hint,
    sourceDocumentId = sourceDocumentId,
    sourceDocumentName = sourceDocumentName,
    sourcePageNumber = sourcePageNumber,
    sourceMessageId = sourceMessageId,
    easeFactor = easeFactor,
    intervalDays = intervalDays,
    repetitions = repetitions,
    nextReviewAt = nextReviewAt,
    lastReviewedAt = lastReviewedAt,
    isDue = isDue,
    previewIntervals = previewIntervals.entries.associate { (k, v) ->
        FlashcardReviewRating.fromRaw(k) to v
    },
    createdAt = createdAt
)

internal fun FlashcardDeckDetailResponseDto.toDomain(): FlashcardDeckDetail = FlashcardDeckDetail(
    id = id,
    title = title,
    description = description,
    subjectId = subjectId,
    subjectName = subjectName,
    documentId = documentId,
    documentTitle = documentTitle,
    totalCards = totalCards,
    dueCards = dueCards,
    masteredCards = masteredCards,
    createdAt = createdAt,
    updatedAt = updatedAt,
    cards = cards.map { it.toDomain() }
)
