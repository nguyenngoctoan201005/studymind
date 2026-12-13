package com.studymind.backend.flashcard.entity

import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.document.entity.Document
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "flashcards",
    indexes = [
        Index(name = "idx_flashcards_deck_next_review", columnList = "deck_id, next_review_at"),
        Index(name = "idx_flashcards_source_doc", columnList = "source_document_id")
    ],
    check = [
        CheckConstraint(name = "ck_flashcards_front", constraint = "length(trim(front_text)) > 0"),
        CheckConstraint(name = "ck_flashcards_back", constraint = "length(trim(back_text)) > 0"),
        CheckConstraint(name = "ck_flashcards_ease", constraint = "ease_factor >= 1.3")
    ]
)
class Flashcard(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "deck_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_flashcards_deck")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var deck: FlashcardDeck,

    @Column(name = "front_text", nullable = false, columnDefinition = "TEXT")
    var frontText: String,

    @Column(name = "back_text", nullable = false, columnDefinition = "TEXT")
    var backText: String,

    @Column(name = "hint", nullable = true, columnDefinition = "TEXT")
    var hint: String? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "source_document_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_flashcards_source_doc")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var sourceDocument: Document? = null,

    @Column(name = "source_document_name", nullable = true, length = 255)
    var sourceDocumentName: String? = null,

    @Column(name = "source_page_number", nullable = true)
    var sourcePageNumber: Int? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "source_message_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_flashcards_source_msg")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var sourceMessage: ChatMessage? = null,

    @Column(name = "ease_factor", nullable = false)
    var easeFactor: Double = 2.5,

    @Column(name = "interval_days", nullable = false)
    var intervalDays: Int = 0,

    @Column(name = "repetitions", nullable = false)
    var repetitions: Int = 0,

    @Column(name = "next_review_at", nullable = false)
    var nextReviewAt: Instant = Instant.now(),

    @Column(name = "last_reviewed_at", nullable = true)
    var lastReviewedAt: Instant? = null,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant? = null,

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant? = null
) {
    @PrePersist
    @PreUpdate
    fun normalize() {
        frontText = frontText.trim()
        backText = backText.trim()
        hint = hint?.trim()?.ifEmpty { null }
    }
}
