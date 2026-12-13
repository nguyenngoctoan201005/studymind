package com.studymind.backend.document.entity

import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.util.UUID

@Entity
@Table(
    name = "document_extracted_pages",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_doc_extracted_pages_doc_ver_page",
            columnNames = ["document_id", "processing_version", "page_number"]
        )
    ],
    indexes = [
        Index(
            name = "idx_doc_extracted_pages_doc_ver",
            columnList = "document_id, processing_version, page_number"
        )
    ]
)
class DocumentExtractedPage(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "document_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(name = "fk_doc_extracted_pages_document")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var document: Document,

    @Column(name = "processing_version", nullable = false)
    var processingVersion: Int = 1,

    @Column(name = "page_number", nullable = false)
    var pageNumber: Int,

    @Column(name = "page_title", length = 255)
    var pageTitle: String? = null,

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    var content: String
)
