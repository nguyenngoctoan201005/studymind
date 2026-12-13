package com.studymind.backend.flashcard.entity

import com.studymind.backend.document.entity.Document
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
    name = "flashcard_decks",
    indexes = [
        Index(name = "idx_flashcard_decks_user_updated", columnList = "user_id, updated_at"),
        Index(name = "idx_flashcard_decks_document", columnList = "document_id"),
        Index(name = "idx_flashcard_decks_subject", columnList = "subject_id")
    ],
    check = [
        CheckConstraint(name = "ck_flashcard_decks_title", constraint = "length(trim(title)) > 0")
    ]
)
class FlashcardDeck(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_flashcard_decks_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "subject_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_flashcard_decks_subject")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var subject: Subject? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(
        name = "document_id",
        nullable = true,
        foreignKey = ForeignKey(name = "fk_flashcard_decks_document")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var document: Document? = null,

    @Column(name = "title", nullable = false, length = 255)
    var title: String,

    @Column(name = "description", nullable = true, columnDefinition = "TEXT")
    var description: String? = null,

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
        description = description?.trim()?.ifEmpty { null }
    }
}
