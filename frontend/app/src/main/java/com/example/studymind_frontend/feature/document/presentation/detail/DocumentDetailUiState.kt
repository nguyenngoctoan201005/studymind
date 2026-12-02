package com.example.studymind_frontend.feature.document.presentation.detail

import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.presentation.library.RenameDialogState
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.ui.navigation.DocumentDetailTab

data class DocumentDetailUiState(
    val documentId: String = "",
    val selectedTab: DocumentDetailTab = DocumentDetailTab.PDF,
    val initialPage: Int? = null,
    val isLoadingDocument: Boolean = true,
    val documentError: String? = null,
    val document: DocumentItem? = null,
    val statusErrorMessage: String? = null,
    val uploadedPollCount: Int = 0,
    val isProcessingActionBusy: Boolean = false,
    val subjects: List<Subject> = emptyList(),
    // Tab 1: PDF Viewer
    val pdfState: PdfLoadUiState = PdfLoadUiState.Loading(0f),
    val isDownloadingPdf: Boolean = false,
    // Tab 2: Summary
    val summaryTab: SummaryTabUiState = SummaryTabUiState(),
    val showDeleteSummaryDialog: Boolean = false,
    val isDeletingSummary: Boolean = false,
    // Reused overlays (DG01, BS04, DG02)
    val renameDialog: RenameDialogState? = null,
    val showAssignSubjectSheet: Boolean = false,
    val isAssigningSubject: Boolean = false,
    val showDeleteDocumentDialog: Boolean = false,
    val isDeletingDocument: Boolean = false
) {
    val subjectName: String?
        get() = document?.subjectId?.let { id -> subjects.firstOrNull { it.id == id }?.name }

    val showProcessNowAction: Boolean
        get() = document?.status == DocumentStatus.UPLOADED && uploadedPollCount >= 3
}

sealed interface DocumentDetailEvent {
    data class ShowMessage(val message: String) : DocumentDetailEvent
    data object NotifyLibraryChanged : DocumentDetailEvent
    data object NavigateBackAfterDelete : DocumentDetailEvent
}
