package com.studymind.backend.quiz.entity

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "quiz_attempt_answers",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_quiz_attempt_answers_question",
            columnNames = ["attempt_id", "question_id"]
        )
    ],
    indexes = [
        Index(name = "idx_quiz_attempt_answers_attempt", columnList = "attempt_id"),
        Index(name = "idx_quiz_attempt_answers_question", columnList = "question_id")
    ]
)
class QuizAttemptAnswer(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "attempt_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_quiz_attempt_answers_attempt")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var attempt: QuizAttempt,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "question_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_quiz_attempt_answers_question")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var question: QuizQuestion,

    @Column(name = "selected_option_index", nullable = true)
    var selectedOptionIndex: Int? = null,

    @Column(name = "is_correct", nullable = false)
    var isCorrect: Boolean = false,

    @CreationTimestamp
    @Column(name = "answered_at", nullable = false, updatable = false)
    var answeredAt: Instant? = null
)
