package com.example.studymind_frontend.feature.document.domain.model

import com.example.studymind_frontend.core.common.AppError
import java.io.InputStream

enum class DocumentStatus {
    UPLOADED,
    PROCESSING,
    READY,
    FAILED;

    companion object {
        fun fromRaw(raw: String?): DocumentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UPLOADED
    }
}

enum class DocumentSourceFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PDF("PDF", ".pdf", "application/pdf"),
    PPTX("PPTX", ".pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    DOCX("DOCX", ".docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    companion object {
        fun fromRaw(raw: String?): DocumentSourceFormat =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PDF

        fun fromFileName(fileName: String?): DocumentSourceFormat? {
            val lower = fileName?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { lower.endsWith(it.extension) }
        }

        fun fromMimeType(mimeType: String?): DocumentSourceFormat? {
            val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.mimeType.equals(normalized, ignoreCase = true) }
        }
    }
}

data class DocumentExtractedPage(
    val pageNumber: Int,
    val pageTitle: String?,
    val content: String
)

data class DocumentPagesData(
    val documentId: String,
    val title: String,
    val sourceFormat: DocumentSourceFormat,
    val totalPages: Int,
    val pages: List<DocumentExtractedPage>
)

data class DocumentItem(
    val id: String,
    val title: String,
    val fileName: String,
    val fileSize: Long,
    val contentType: String,
    val totalPages: Int?,
    val totalChunks: Int,
    val processingVersion: Int,
    val status: DocumentStatus,
    val subjectId: String?,
    val processedAt: String?,
    val createdAt: String,
    val updatedAt: String,
    val lastReadPage: Int? = null,
    val maxReadPage: Int = 0,
    val readingProgressPercent: Int = 0,
    val lastOpenedAt: String? = null,
    val sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF
)

data class DocumentStatusSnapshot(
    val documentId: String,
    val status: DocumentStatus,
    val errorMessage: String?,
    val totalPages: Int?,
    val totalChunks: Int,
    val processingVersion: Int,
    val processedAt: String?,
    val updatedAt: String
)

data class DocumentProcessingTicket(
    val documentId: String,
    val status: DocumentStatus,
    val processingVersion: Int
)

/**
 * Single-select subject filter preventing conflicting `subjectId` + `uncategorized=true` requests.
 */
sealed interface SubjectFilter {
    data object All : SubjectFilter
    data object Uncategorized : SubjectFilter
    data class BySubject(val subjectId: String) : SubjectFilter
}

enum class DocumentSortOption(val apiValue: String, val label: String) {
    CREATED_DESC("createdAt,desc", "Mới tải lên nhất"),
    CREATED_ASC("createdAt,asc", "Cũ nhất trước"),
    UPDATED_DESC("updatedAt,desc", "Cập nhật gần nhất"),
    TITLE_ASC("title,asc", "Tên A–Z"),
    TITLE_DESC("title,desc", "Tên Z–A"),
    FILE_SIZE_DESC("fileSize,desc", "Dung lượng lớn nhất")
}

data class DocumentQuery(
    val keyword: String = "",
    val subjectFilter: SubjectFilter = SubjectFilter.All,
    val statusFilter: DocumentStatus? = null,
    val sort: DocumentSortOption = DocumentSortOption.CREATED_DESC
) {
    val hasActiveFilterOrSort: Boolean
        get() = statusFilter != null || sort != DocumentSortOption.CREATED_DESC

    val hasAnyFilter: Boolean
        get() = keyword.isNotBlank() || subjectFilter !is SubjectFilter.All || statusFilter != null
}

data class PdfUploadPayload(
    val fileName: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val title: String?,
    val subjectId: String?,
    val openStream: () -> InputStream?
)

sealed interface DocumentUploadOutcome {
    data class Completed(val document: DocumentItem) : DocumentUploadOutcome
    data class UploadedButSubjectAssignFailed(
        val document: DocumentItem,
        val targetSubjectId: String,
        val assignError: AppError
    ) : DocumentUploadOutcome
}
