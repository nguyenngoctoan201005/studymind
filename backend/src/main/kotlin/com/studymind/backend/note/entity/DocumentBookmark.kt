package com.studymind.backend.note.entity

import com.studymind.backend.document.entity.Document
import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "document_bookmarks",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_document_bookmarks_user_doc_page",
            columnNames = ["user_id", "document_id", "page_number"]
        )
    ],
    indexes = [
        Index(
            name = "idx_document_bookmarks_user_doc",
            columnList = "user_id, document_id, page_number"
        )
    ],
    check = [
        CheckConstraint(
            name = "ck_document_bookmarks_page_number",
            constraint = "page_number >= 1"
        )
    ]
)
class DocumentBookmark(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_document_bookmarks_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "document_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_document_bookmarks_document")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var document: Document,

    @Column(name = "page_number", nullable = false)
    var pageNumber: Int,

    @Column(name = "label", length = 120)
    var label: String? = null,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant? = null
)
