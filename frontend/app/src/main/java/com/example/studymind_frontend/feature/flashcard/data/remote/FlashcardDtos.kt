package com.example.studymind_frontend.feature.flashcard.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class CreateFlashcardDeckRequestDto(
    val title: String,
    val description: String? = null,
    val documentId: String? = null,
    val subjectId: String? = null
)

@Serializable
data class UpdateFlashcardDeckRequestDto(
    val title: String? = null,
    val description: String? = null
)

@Serializable
data class GenerateFlashcardDeckRequestDto(
    val documentId: String? = null,
    val subjectId: String? = null,
    val title: String? = null,
    val cardCount: Int = 10,
    val pageFrom: Int? = null,
    val pageTo: Int? = null
)

@Serializable
data class CreateFlashcardsFromMessageRequestDto(
    val messageId: String,
    val deckId: String? = null,
    val maxCards: Int = 2
)

@Serializable
data class CreateFlashcardRequestDto(
    val frontText: String,
    val backText: String,
    val hint: String? = null,
    val sourceDocumentId: String? = null,
    val sourcePageNumber: Int? = null
)

@Serializable
data class UpdateFlashcardRequestDto(
    val frontText: String? = null,
    val backText: String? = null,
    val hint: String? = null
)

@Serializable
data class ReviewFlashcardRequestDto(
    val rating: String
)

@Serializable
data class FlashcardDeckSummaryResponseDto(
    val id: String,
    val title: String,
    val description: String? = null,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val documentId: String? = null,
    val documentTitle: String? = null,
    val totalCards: Long = 0L,
    val dueCards: Long = 0L,
    val masteredCards: Long = 0L,
    val createdAt: String,
    val updatedAt: String
)

@Serializable
data class FlashcardResponseDto(
    val id: String,
    val deckId: String,
    val deckTitle: String,
    val frontText: String,
    val backText: String,
    val hint: String? = null,
    val sourceDocumentId: String? = null,
    val sourceDocumentName: String? = null,
    val sourcePageNumber: Int? = null,
    val sourceMessageId: String? = null,
    val easeFactor: Double = 2.5,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val nextReviewAt: String,
    val lastReviewedAt: String? = null,
    val isDue: Boolean = true,
    val previewIntervals: Map<String, Int> = emptyMap(),
    val createdAt: String
)

@Serializable
data class FlashcardDeckDetailResponseDto(
    val id: String,
    val title: String,
    val description: String? = null,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val documentId: String? = null,
    val documentTitle: String? = null,
    val totalCards: Long = 0L,
    val dueCards: Long = 0L,
    val masteredCards: Long = 0L,
    val createdAt: String,
    val updatedAt: String,
    val cards: List<FlashcardResponseDto> = emptyList()
)

@Serializable
data class DueFlashcardsResponseDto(
    val totalDueCount: Long = 0L,
    val cards: List<FlashcardResponseDto> = emptyList()
)

@Serializable
data class CreateFromMessageResponseDto(
    val deckId: String,
    val deckTitle: String,
    val createdCards: List<FlashcardResponseDto> = emptyList()
)
