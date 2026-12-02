
package com.studymind.backend.document.entity

import com.studymind.backend.document.enums.SummaryType
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "document_summaries",

    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_document_summaries_type",
            columnNames = [
                "document_id",
                "summary_type"
            ]
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_document_summaries_version",
            constraint = "processing_version >= 1"
        ),
        CheckConstraint(
            name = "ck_document_summaries_content",
            constraint = "length(trim(content)) > 0"
        ),
        CheckConstraint(
            name = "ck_document_summaries_model",
            constraint = "length(trim(model_name)) > 0"
        )
    ]
)
class DocumentSummary(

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
        name = "document_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_document_summaries_document"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var document: Document,

    @Enumerated(EnumType.STRING)
    @Column(
        name = "summary_type",
        nullable = false,
        length = 30,
        updatable = false
    )
    var summaryType: SummaryType,

    @Column(
        name = "content",
        nullable = false,
        columnDefinition = "TEXT"
    )
    var content: String,

    @Column(
        name = "model_name",
        nullable = false,
        length = 150
    )
    var modelName: String,

    @Column(
        name = "processing_version",
        nullable = false
    )
    var processingVersion: Int,

    @CreationTimestamp
    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    var createdAt: Instant? = null,

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant? = null
)
