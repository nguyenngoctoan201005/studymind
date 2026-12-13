package com.studymind.backend.note.entity

import com.studymind.backend.chat.entity.ChatMessage
import com.studymind.backend.document.entity.Document
import com.studymind.backend.note.enums.NoteColorTag
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.ColumnDefault
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "study_notes",
    indexes = [
        Index(
            name = "idx_study_notes_user_pinned_updated",
            columnList = "user_id, is_pinned, updated_at"
        ),
        Index(
            name = "idx_study_notes_user_doc",
            columnList = "user_id, document_id"
        ),
        Index(
            name = "idx_study_notes_user_subject",
            columnList = "user_id, subject_id"
        )
    ],
    check = [
        CheckConstraint(
            name = "ck_study_notes_title",
            constraint = "length(trim(title)) > 0"
        ),
        CheckConstraint(
            name = "ck_study_notes_content",
            constraint = "length(trim(content)) > 0"
        ),
        CheckConstraint(
            name = "ck_study_notes_page_number",
            constraint = "page_number IS NULL OR page_number >= 1"
        )
    ]
)
class StudyNote(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_study_notes_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "subject_id",
        foreignKey = ForeignKey(name = "fk_study_notes_subject")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var subject: Subject? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "document_id",
        foreignKey = ForeignKey(name = "fk_study_notes_document")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var document: Document? = null,

    @Column(name = "page_number")
    var pageNumber: Int? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "message_id",
        foreignKey = ForeignKey(name = "fk_study_notes_message")
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var sourceMessage: ChatMessage? = null,

    @Column(name = "title", nullable = false, length = 200)
    var title: String,

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    var content: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "color_tag", nullable = false, length = 20)
    @ColumnDefault("'DEFAULT'")
    var colorTag: NoteColorTag = NoteColorTag.DEFAULT,

    @Column(name = "is_pinned", nullable = false)
    @ColumnDefault("false")
    var isPinned: Boolean = false,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant? = null,

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant? = null
) {
    @PrePersist
    @PreUpdate
    fun normalizeFields() {
        title = title.trim()
        content = content.trim()
    }
}
