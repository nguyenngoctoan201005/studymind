package com.studymind.backend.quiz.entity

import com.studymind.backend.document.entity.Document
import com.studymind.backend.quiz.enums.QuizDifficulty
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "quizzes",
    indexes = [
        Index(name = "idx_quizzes_user_created", columnList = "user_id, created_at"),
        Index(name = "idx_quizzes_document", columnList = "document_id"),
        Index(name = "idx_quizzes_subject", columnList = "subject_id")
    ],
    check = [
        CheckConstraint(name = "ck_quizzes_title", constraint = "length(trim(title)) > 0"),
        CheckConstraint(name = "ck_quizzes_question_count", constraint = "question_count >= 1")
    ]
)
class Quiz(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_quizzes_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "subject_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_quizzes_subject")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var subject: Subject? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "document_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_quizzes_document")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var document: Document? = null,

    @Column(name = "title", nullable = false, length = 255)
    var title: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "difficulty", nullable = false, length = 20)
    var difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,

    @Column(name = "question_count", nullable = false)
    var questionCount: Int,

    @Column(name = "page_from", nullable = true)
    var pageFrom: Int? = null,

    @Column(name = "page_to", nullable = true)
    var pageTo: Int? = null,

    @Column(name = "model_name", nullable = false, length = 150)
    var modelName: String,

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
        title = title.trim()
        modelName = modelName.trim()
    }
}
