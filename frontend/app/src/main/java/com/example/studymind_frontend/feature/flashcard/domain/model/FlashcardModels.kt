package com.example.studymind_frontend.feature.flashcard.domain.model

enum class FlashcardReviewRating(
    val apiValue: String,
    val label: String,
    val shortDescription: String
) {
    AGAIN("AGAIN", "Quên", "Ôn lại sớm"),
    HARD("HARD", "Khó", "Nhớ mơ hồ"),
    GOOD("GOOD", "Tốt", "Nhớ chính xác"),
    EASY("EASY", "Dễ", "Nhớ tức thì");

    companion object {
        fun fromRaw(raw: String?): FlashcardReviewRating =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GOOD
    }
}

data class FlashcardDeckSummary(
    val id: String,
    val title: String,
    val description: String?,
    val subjectId: String?,
    val subjectName: String?,
    val documentId: String?,
    val documentTitle: String?,
    val totalCards: Long,
    val dueCards: Long,
    val masteredCards: Long,
    val createdAt: String,
    val updatedAt: String
)

data class FlashcardItem(
    val id: String,
    val deckId: String,
    val deckTitle: String,
    val frontText: String,
    val backText: String,
    val hint: String?,
    val sourceDocumentId: String?,
    val sourceDocumentName: String?,
    val sourcePageNumber: Int?,
    val sourceMessageId: String?,
    val easeFactor: Double,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAt: String,
    val lastReviewedAt: String?,
    val isDue: Boolean,
    val previewIntervals: Map<FlashcardReviewRating, Int>,
    val createdAt: String
)

data class FlashcardDeckDetail(
    val id: String,
    val title: String,
    val description: String?,
    val subjectId: String?,
    val subjectName: String?,
    val documentId: String?,
    val documentTitle: String?,
    val totalCards: Long,
    val dueCards: Long,
    val masteredCards: Long,
    val createdAt: String,
    val updatedAt: String,
    val cards: List<FlashcardItem>
)

data class DueFlashcardsQueue(
    val totalDueCount: Long,
    val cards: List<FlashcardItem>
)

data class CreatedMessageFlashcards(
    val deckId: String,
    val deckTitle: String,
    val createdCards: List<FlashcardItem>
)
