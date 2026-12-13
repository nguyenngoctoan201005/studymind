
package com.studymind.backend.document.entity

import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.subject.entity.Subject
import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.ColumnDefault
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "documents",

    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_documents_file_path",
            columnNames = ["file_path"]
        )
    ],

    indexes = [
        Index(
            name = "idx_documents_user_created",
            columnList = "user_id, created_at"
        ),
        Index(
            name = "idx_documents_subject_id",
            columnList = "subject_id"
        ),
        Index(
            name = "idx_documents_user_status",
            columnList = "user_id, status"
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_documents_title",
            constraint = "length(trim(title)) > 0"
        ),
        CheckConstraint(
            name = "ck_documents_file_size",
            constraint = "file_size > 0"
        ),
        CheckConstraint(
            name = "ck_documents_total_pages",
            constraint = "total_pages IS NULL OR total_pages > 0"
        ),
        CheckConstraint(
            name = "ck_documents_total_chunks",
            constraint = "total_chunks >= 0"
        ),
        CheckConstraint(
            name = "ck_documents_processing_version",
            constraint = "processing_version >= 1"
        ),
        CheckConstraint(
            name = "ck_documents_last_read_page",
            constraint = "last_read_page IS NULL OR last_read_page >= 1"
        ),
        CheckConstraint(
            name = "ck_documents_max_read_page",
            constraint = "max_read_page >= 0"
        ),
        CheckConstraint(
            name = "ck_documents_ready",
            constraint = """
                status <> 'READY' OR (
                    total_pages IS NOT NULL
                    AND total_pages > 0
                    AND total_chunks > 0
                    AND processed_at IS NOT NULL
                )
            """
        )
    ]
)
class Document(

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
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_documents_user"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
        name = "subject_id",
        foreignKey = ForeignKey(
            name = "fk_documents_subject"
        )
    )
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var subject: Subject? = null,

    @Column(
        name = "title",
        nullable = false,
        length = 255
    )
    var title: String,

    @Column(
        name = "file_name",
        nullable = false,
        length = 255
    )
    var fileName: String,

    @Column(
        name = "file_path",
        nullable = false,
        length = 1024
    )
    var filePath: String,

    @Column(name = "file_size", nullable = false)
    var fileSize: Long,

    @Column(
        name = "content_type",
        nullable = false,
        length = 100
    )
    @ColumnDefault("'application/pdf'")
    var contentType: String = "application/pdf",

    @Enumerated(EnumType.STRING)
    @Column(
        name = "source_format",
        nullable = false,
        length = 16
    )
    @ColumnDefault("'PDF'")
    var sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF,

    @Enumerated(EnumType.STRING)
    @Column(
        name = "status",
        nullable = false,
        length = 20
    )
    @ColumnDefault("'UPLOADED'")
    var status: DocumentStatus = DocumentStatus.UPLOADED,

    @Column(name = "total_pages")
    var totalPages: Int? = null,

    @Column(name = "total_chunks", nullable = false)
    @ColumnDefault("0")
    var totalChunks: Int = 0,

    @Column(
        name = "processing_version",
        nullable = false
    )
    @ColumnDefault("1")
    var processingVersion: Int = 1,

    @Column(
        name = "error_message",
        columnDefinition = "TEXT"
    )
    var errorMessage: String? = null,

    @Column(name = "processed_at")
    var processedAt: Instant? = null,

    @Column(name = "last_read_page")
    var lastReadPage: Int? = null,

    @Column(name = "max_read_page", nullable = false)
    @ColumnDefault("0")
    var maxReadPage: Int = 0,

    @Column(name = "last_opened_at")
    var lastOpenedAt: Instant? = null,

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
) {
    @PrePersist
    @PreUpdate
    fun normalizeTitle() {
        title = title.trim()
    }
}
