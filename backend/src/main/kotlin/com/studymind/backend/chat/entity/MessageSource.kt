
package com.studymind.backend.chat.entity

import com.studymind.backend.document.entity.Document
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.util.UUID

@Entity
@Table(
    name = "message_sources",

    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_message_sources_order",
            columnNames = [
                "message_id",
                "source_order"
            ]
        )
    ],

    indexes = [
        Index(
            name = "idx_message_sources_document",
            columnList = "document_id"
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_message_sources_page",
            constraint = "page_number >= 1"
        ),
        CheckConstraint(
            name = "ck_message_sources_version",
            constraint = "processing_version >= 1"
        ),
        CheckConstraint(
            name = "ck_message_sources_order",
            constraint = "source_order >= 1"
        ),
        CheckConstraint(
            name = "ck_message_sources_excerpt",
            constraint = "length(trim(excerpt)) > 0"
        ),
        CheckConstraint(
            name = "ck_message_sources_document_name",
            constraint = "length(trim(document_name)) > 0"
        ),
        CheckConstraint(
            name = "ck_message_sources_score",
            constraint = """
                relevance_score >= -1.0
                AND relevance_score <= 1.0
            """
        )
    ]
)
class MessageSource(

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(
        name = "id",
        nullable = false,
        updatable = false
    )
    var id: UUID? = null,

    @ManyToOne(
        fetch = FetchType.LAZY,
        optional = false
    )
    @JoinColumn(
        name = "message_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_message_sources_message"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var message: ChatMessage,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "document_id",
        foreignKey = ForeignKey(
            name = "fk_message_sources_document"
        )
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var document: Document? = null,

    @Column(
        name = "qdrant_point_id",
        nullable = false,
        updatable = false
    )
    var qdrantPointId: UUID,

    @Column(
        name = "document_name",
        nullable = false,
        length = 255,
        updatable = false
    )
    var documentName: String,

    @Column(
        name = "page_number",
        nullable = false,
        updatable = false
    )
    var pageNumber: Int,

    @Column(
        name = "excerpt",
        nullable = false,
        columnDefinition = "TEXT",
        updatable = false
    )
    var excerpt: String,

    @Column(
        name = "relevance_score",
        nullable = false,
        updatable = false
    )
    var relevanceScore: Double,

    @Column(
        name = "processing_version",
        nullable = false,
        updatable = false
    )
    var processingVersion: Int,

    @Column(
        name = "source_order",
        nullable = false,
        updatable = false
    )
    var sourceOrder: Int
)
