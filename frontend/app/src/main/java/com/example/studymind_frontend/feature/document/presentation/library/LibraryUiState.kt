package com.example.studymind_frontend.feature.document.presentation.library

import android.net.Uri
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatusSnapshot
import com.example.studymind_frontend.feature.subject.domain.model.Subject

data class SelectedPdfFile(
    val uri: Uri,
    val fileName: String,
    val mimeType: String?,
    val sizeBytes: Long
)

data class UploadSheetState(
    val selectedFile: SelectedPdfFile? = null,
    val title: String = "",
    val selectedSubjectId: String? = null,
    val fileError: String? = null,
    val titleError: String? = null,
    val bannerError: String? = null,
    val isUploading: Boolean = false,
    val uploadProgress: Float = 0f
)

data class RenameDialogState(
    val documentId: String,
    val title: String,
    val titleError: String? = null,
    val bannerError: String? = null,
    val isSubmitting: Boolean = false
)

data class PendingSubjectRetry(
    val documentId: String,
    val subjectId: String
)

data class LibraryUiState(
    val query: DocumentQuery = DocumentQuery(),
    val subjects: List<Subject> = emptyList(),
    val isLoadingSubjects: Boolean = false,
    // Live status overrides from GET /documents/{id}/status polling
    val statusOverlays: Map<String, DocumentStatusSnapshot> = emptyMap(),
    // Counts consecutive UPLOADED polls per document to reveal "Xử lý ngay" after grace period
    val uploadedPollCounts: Map<String, Int> = emptyMap(),
    // Tracks per-document in-flight quick actions (retry / process)
    val busyDocumentIds: Set<String> = emptySet(),
    // Active Modal Bottom Sheets (BS01-BS04)
    val uploadSheet: UploadSheetState? = null,
    val showFilterSortSheet: Boolean = false,
    val actionSheetDocument: DocumentItem? = null,
    val assignSubjectDocument: DocumentItem? = null,
    val isAssigningSubject: Boolean = false,
    // Active Dialogs (DG01-DG02)
    val renameDialog: RenameDialogState? = null,
    val deleteDialogDocument: DocumentItem? = null,
    val isDeletingDocument: Boolean = false
) {
    val subjectNameById: Map<String, String>
        get() = subjects.associate { it.id to it.name }

    fun effectiveDocument(item: DocumentItem): DocumentItem {
        val overlay = statusOverlays[item.id] ?: return item
        return item.copy(
            status = overlay.status,
            totalPages = overlay.totalPages ?: item.totalPages,
            totalChunks = overlay.totalChunks,
            processingVersion = overlay.processingVersion,
            processedAt = overlay.processedAt ?: item.processedAt,
            updatedAt = overlay.updatedAt
        )
    }

    fun showProcessNowFor(documentId: String, status: DocumentStatus): Boolean {
        if (status != DocumentStatus.UPLOADED) return false
        return (uploadedPollCounts[documentId] ?: 0) >= UPLOADED_GRACE_POLL_COUNT
    }

    fun errorMessageFor(documentId: String): String? =
        statusOverlays[documentId]?.errorMessage

    companion object {
        const val UPLOADED_GRACE_POLL_COUNT = 3
    }
}

sealed interface LibraryEvent {
    data class ShowMessage(
        val message: String,
        val actionLabel: String? = null,
        val pendingSubjectRetry: PendingSubjectRetry? = null
    ) : LibraryEvent

    data object RefreshDocuments : LibraryEvent
}
