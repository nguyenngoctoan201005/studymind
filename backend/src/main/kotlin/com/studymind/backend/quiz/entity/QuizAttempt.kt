package com.studymind.backend.quiz.entity

import com.studymind.backend.quiz.enums.QuizAttemptStatus
import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "quiz_attempts",
    indexes = [
        Index(name = "idx_quiz_attempts_quiz_user", columnList = "quiz_id, user_id"),
        Index(name = "idx_quiz_attempts_user_started", columnList = "user_id, started_at")
    ]
)
class QuizAttempt(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "quiz_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_quiz_attempts_quiz")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var quiz: Quiz,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_quiz_attempts_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @Column(name = "score", nullable = false)
    var score: Double = 0.0,

    @Column(name = "total_questions", nullable = false)
    var totalQuestions: Int,

    @Column(name = "correct_count", nullable = false)
    var correctCount: Int = 0,

    @Column(name = "duration_seconds", nullable = false)
    var durationSeconds: Int = 0,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    var status: QuizAttemptStatus = QuizAttemptStatus.IN_PROGRESS,

    @CreationTimestamp
    @Column(name = "started_at", nullable = false, updatable = false)
    var startedAt: Instant? = null,

    @Column(name = "completed_at", nullable = true)
    var completedAt: Instant? = null
)
