package com.studymind.backend.analytics.entity

import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.ColumnDefault
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Entity
@Table(
    name = "daily_study_stats",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_daily_study_stats_user_date",
            columnNames = ["user_id", "study_date"]
        )
    ],
    indexes = [
        Index(
            name = "idx_daily_study_stats_user_date",
            columnList = "user_id, study_date"
        )
    ],
    check = [
        CheckConstraint(
            name = "ck_daily_study_stats_non_negative",
            constraint = "total_seconds >= 0 AND reading_updates >= 0 AND flashcards_reviewed >= 0 AND quizzes_completed >= 0"
        )
    ]
)
class DailyStudyStat(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_daily_study_stats_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @Column(name = "study_date", nullable = false)
    var studyDate: LocalDate,

    @Column(name = "total_seconds", nullable = false)
    @ColumnDefault("0")
    var totalSeconds: Int = 0,

    @Column(name = "reading_updates", nullable = false)
    @ColumnDefault("0")
    var readingUpdates: Int = 0,

    @Column(name = "flashcards_reviewed", nullable = false)
    @ColumnDefault("0")
    var flashcardsReviewed: Int = 0,

    @Column(name = "quizzes_completed", nullable = false)
    @ColumnDefault("0")
    var quizzesCompleted: Int = 0,

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant? = null
)
