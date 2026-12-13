package com.studymind.backend.flashcard.entity

import com.studymind.backend.flashcard.enums.FlashcardReviewRating
import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "flashcard_review_logs",
    indexes = [
        Index(name = "idx_flashcard_review_logs_card", columnList = "flashcard_id"),
        Index(name = "idx_flashcard_review_logs_user_time", columnList = "user_id, reviewed_at")
    ]
)
class FlashcardReviewLog(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "flashcard_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_flashcard_review_logs_card")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var flashcard: Flashcard,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_flashcard_review_logs_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @Enumerated(EnumType.STRING)
    @Column(name = "rating", nullable = false, length = 16)
    var rating: FlashcardReviewRating,

    @Column(name = "previous_interval_days", nullable = false)
    var previousIntervalDays: Int,

    @Column(name = "new_interval_days", nullable = false)
    var newIntervalDays: Int,

    @Column(name = "previous_ease_factor", nullable = false)
    var previousEaseFactor: Double,

    @Column(name = "new_ease_factor", nullable = false)
    var newEaseFactor: Double,

    @CreationTimestamp
    @Column(name = "reviewed_at", nullable = false, updatable = false)
    var reviewedAt: Instant? = null
)
