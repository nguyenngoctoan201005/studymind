package com.studymind.backend.flashcard.dto

import com.studymind.backend.flashcard.enums.FlashcardReviewRating
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

data class CreateFlashcardDeckRequest(
    @field:NotBlank(message = "Title must not be blank")
    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String,

    @field:Size(max = 1000)
    val description: String? = null,

    val documentId: UUID? = null,
    val subjectId: UUID? = null
)

data class UpdateFlashcardDeckRequest(
    @field:Size(max = 255, message = "Title must not exceed 255 characters")
    val title: String? = null,

    @field:Size(max = 1000)
    val description: String? = null
)

data class GenerateFlashcardDeckRequest(
    val documentId: UUID? = null,
    val subjectId: UUID? = null,

    @field:Size(max = 255)
    val title: String? = null,

    @field:Min(3, message = "Card count must be at least 3")
    @field:Max(30, message = "Card count must not exceed 30")
    val cardCount: Int = 10,

    @field:Min(1)
    val pageFrom: Int? = null,

    @field:Min(1)
    val pageTo: Int? = null
)

data class CreateFlashcardsFromMessageRequest(
    val messageId: UUID,
    val deckId: UUID? = null,
    @field:Min(1)
    @field:Max(5)
    val maxCards: Int = 2
)

data class CreateFlashcardRequest(
    @field:NotBlank(message = "Front text must not be blank")
    @field:Size(max = 2000)
    val frontText: String,

    @field:NotBlank(message = "Back text must not be blank")
    @field:Size(max = 4000)
    val backText: String,

    @field:Size(max = 1000)
    val hint: String? = null,

    val sourceDocumentId: UUID? = null,
    val sourcePageNumber: Int? = null
)

data class UpdateFlashcardRequest(
    @field:Size(max = 2000)
    val frontText: String? = null,

    @field:Size(max = 4000)
    val backText: String? = null,

    @field:Size(max = 1000)
    val hint: String? = null
)

data class ReviewFlashcardRequest(
    val rating: FlashcardReviewRating
)

data class FlashcardDeckSummaryResponse(
    val id: UUID,
    val title: String,
    val description: String?,
    val subjectId: UUID?,
    val subjectName: String?,
    val documentId: UUID?,
    val documentTitle: String?,
    val totalCards: Long,
    val dueCards: Long,
    val masteredCards: Long,
    val createdAt: Instant,
    val updatedAt: Instant
)

data class FlashcardResponse(
    val id: UUID,
    val deckId: UUID,
    val deckTitle: String,
    val frontText: String,
    val backText: String,
    val hint: String?,
    val sourceDocumentId: UUID?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceMessageId: UUID?,
    val easeFactor: Double,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAt: Instant,
    val lastReviewedAt: Instant?,
    val isDue: Boolean,
    val previewIntervals: Map<FlashcardReviewRating, Int>,
    val createdAt: Instant
)

data class FlashcardDeckDetailResponse(
    val id: UUID,
    val title: String,
    val description: String?,
    val subjectId: UUID?,
    val subjectName: String?,
    val documentId: UUID?,
    val documentTitle: String?,
    val totalCards: Long,
    val dueCards: Long,
    val masteredCards: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
    val cards: List<FlashcardResponse>
)

data class DueFlashcardsResponse(
    val totalDueCount: Long,
    val cards: List<FlashcardResponse>
)

data class CreateFromMessageResponse(
    val deckId: UUID,
    val deckTitle: String,
    val createdCards: List<FlashcardResponse>
)
