package com.example.studymind_frontend.feature.document.presentation.library

import android.content.ContentResolver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentSortOption
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatusSnapshot
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val documentRepository: DocumentRepository,
    private val subjectRepository: SubjectRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _events = Channel<LibraryEvent>(Channel.BUFFERED)
    val events: Flow<LibraryEvent> = _events.receiveAsFlow()

    // Polling state controlled strictly by screen Lifecycle (STARTED/STOPPED)
    private var isPollingActive = false
    private var observedPendingDocIds: Set<String> = emptySet()
    private val inFlightStatusPolls = mutableSetOf<String>()
    private var pollingJob: Job? = null

    private val debouncedKeyword: Flow<String> = _uiState
        .map { it.query.keyword.trim() }
        .distinctUntilChanged()
        .debounce { keyword -> if (keyword.isEmpty()) 0L else AppConfig.SEARCH_DEBOUNCE_MS }

    private val filterSortFlow = _uiState
        .map { Triple(it.query.subjectFilter, it.query.statusFilter, it.query.sort) }
        .distinctUntilChanged()

    val pagedDocuments: Flow<PagingData<DocumentItem>> = combine(
        debouncedKeyword,
        filterSortFlow
    ) { keyword, (subjectFilter, statusFilter, sort) ->
        DocumentQuery(
            keyword = keyword,
            subjectFilter = subjectFilter,
            statusFilter = statusFilter,
            sort = sort
        )
    }.flatMapLatest { query ->
        documentRepository.observeDocumentsPaged(query)
    }.cachedIn(viewModelScope)

    init {
        loadSubjects()
    }

    fun loadSubjects() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSubjects = true) }
            when (val result = subjectRepository.getAllSubjects()) {
                is AppResult.Success -> {
                    val loaded = result.data
                    _uiState.update { state ->
                        // If the currently selected subject was deleted from S05, safely reset to All
                        val currentFilter = state.query.subjectFilter
                        val resolvedFilter = if (
                            currentFilter is SubjectFilter.BySubject &&
                            loaded.none { it.id == currentFilter.subjectId }
                        ) {
                            SubjectFilter.All
                        } else {
                            currentFilter
                        }
                        state.copy(
                            subjects = loaded,
                            isLoadingSubjects = false,
                            query = state.query.copy(subjectFilter = resolvedFilter)
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoadingSubjects = false) }
                }
            }
        }
    }

    fun onPullToRefresh() {
        _uiState.update {
            it.copy(
                statusOverlays = emptyMap(),
                uploadedPollCounts = emptyMap()
            )
        }
        loadSubjects()
        _events.trySend(LibraryEvent.RefreshDocuments)
    }

    fun onSearchQueryChange(keyword: String) {
        _uiState.update { state ->
            state.copy(query = state.query.copy(keyword = keyword))
        }
    }

    fun onSelectSubjectFilter(filter: SubjectFilter) {
        _uiState.update { state ->
            state.copy(query = state.query.copy(subjectFilter = filter))
        }
    }

    fun onSubjectSelectedFromSubjectsScreen(subjectId: String) {
        loadSubjects()
        onSelectSubjectFilter(SubjectFilter.BySubject(subjectId))
    }

    fun onClearAllFilters() {
        _uiState.update { state ->
            state.copy(query = DocumentQuery())
        }
    }

    // BS02: Filter & Sort Sheet
    fun onOpenFilterSortSheet() {
        _uiState.update { it.copy(showFilterSortSheet = true) }
    }

    fun onDismissFilterSortSheet() {
        _uiState.update { it.copy(showFilterSortSheet = false) }
    }

    fun onApplyFilterSort(status: DocumentStatus?, sort: DocumentSortOption) {
        _uiState.update { state ->
            state.copy(
                showFilterSortSheet = false,
                query = state.query.copy(statusFilter = status, sort = sort)
            )
        }
    }

    // BS01: Upload PDF Sheet
    fun onOpenUploadSheet() {
        val defaultSubjectId = (_uiState.value.query.subjectFilter as? SubjectFilter.BySubject)?.subjectId
        _uiState.update {
            it.copy(uploadSheet = UploadSheetState(selectedSubjectId = defaultSubjectId))
        }
    }

    fun onDismissUploadSheet() {
        if (_uiState.value.uploadSheet?.isUploading == true) return
        _uiState.update { it.copy(uploadSheet = null) }
    }

    fun onPdfSelected(file: SelectedPdfFile) {
        val validationError = DocumentValidation.validatePdfSelection(
            fileName = file.fileName,
            mimeType = file.mimeType,
            sizeBytes = file.sizeBytes
        )
        if (validationError != null) {
            _uiState.update { state ->
                state.copy(
                    uploadSheet = state.uploadSheet?.copy(
                        selectedFile = null,
                        fileError = validationError,
                        bannerError = null
                    )
                )
            }
            return
        }

        val suggestedTitle = DocumentValidation.suggestTitleFromFileName(file.fileName)
        _uiState.update { state ->
            state.copy(
                uploadSheet = state.uploadSheet?.copy(
                    selectedFile = file,
                    title = suggestedTitle,
                    fileError = null,
                    titleError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onUploadTitleChange(title: String) {
        _uiState.update { state ->
            state.copy(
                uploadSheet = state.uploadSheet?.copy(
                    title = title,
                    titleError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onUploadSubjectSelected(subjectId: String?) {
        _uiState.update { state ->
            state.copy(
                uploadSheet = state.uploadSheet?.copy(selectedSubjectId = subjectId)
            )
        }
    }

    fun onConfirmUpload(contentResolver: ContentResolver) {
        val sheet = _uiState.value.uploadSheet ?: return
        if (sheet.isUploading) return

        val file = sheet.selectedFile
        if (file == null) {
            _uiState.update { state ->
                state.copy(uploadSheet = sheet.copy(fileError = "Vui lòng chọn một tệp PDF."))
            }
            return
        }

        val titleError = DocumentValidation.validateOptionalUploadTitle(sheet.title)
        if (titleError != null) {
            _uiState.update { state ->
                state.copy(uploadSheet = sheet.copy(titleError = titleError))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    uploadSheet = sheet.copy(
                        isUploading = true,
                        uploadProgress = 0f,
                        fileError = null,
                        titleError = null,
                        bannerError = null
                    )
                )
            }

            val payload = PdfUploadPayload(
                fileName = file.fileName,
                mimeType = file.mimeType,
                sizeBytes = file.sizeBytes,
                title = sheet.title.trim().takeIf { it.isNotEmpty() },
                subjectId = sheet.selectedSubjectId,
                openStream = { contentResolver.openInputStream(file.uri) }
            )

            val result = documentRepository.uploadPdf(
                payload = payload,
                onProgress = { progress ->
                    _uiState.update { state ->
                        state.copy(uploadSheet = state.uploadSheet?.copy(uploadProgress = progress))
                    }
                }
            )

            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(uploadSheet = null) }
                    loadSubjects()
                    _events.send(LibraryEvent.RefreshDocuments)

                    when (val outcome = result.data) {
                        is DocumentUploadOutcome.Completed -> {
                            trackNewlyUploadedDocument(outcome.document.id)
                            _events.send(
                                LibraryEvent.ShowMessage("Đã tải lên \"${outcome.document.title}\". Hệ thống đang tự động xử lý.")
                            )
                        }
                        is DocumentUploadOutcome.UploadedButSubjectAssignFailed -> {
                            trackNewlyUploadedDocument(outcome.document.id)
                            _events.send(
                                LibraryEvent.ShowMessage(
                                    message = "Đã tải lên tài liệu nhưng chưa gán được môn học.",
                                    actionLabel = "Thử gán lại",
                                    pendingSubjectRetry = PendingSubjectRetry(
                                        documentId = outcome.document.id,
                                        subjectId = outcome.targetSubjectId
                                    )
                                )
                            )
                        }
                    }
                }
                is AppResult.Error -> {
                    val uiError = UiErrorMapper.map(result.error)
                    val isFileLevelError = (result.error as? AppError.Api)?.errorCode in setOf(
                        ApiErrorCode.FILE_TOO_LARGE,
                        ApiErrorCode.UNSUPPORTED_FILE_TYPE,
                        ApiErrorCode.INVALID_PDF_FILE,
                        ApiErrorCode.EMPTY_FILE
                    )
                    _uiState.update { state ->
                        state.copy(
                            uploadSheet = state.uploadSheet?.copy(
                                isUploading = false,
                                uploadProgress = 0f,
                                fileError = if (isFileLevelError) uiError.message else null,
                                bannerError = if (isFileLevelError) null else uiError.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun retryAssignSubject(retry: PendingSubjectRetry) {
        viewModelScope.launch {
            when (val result = documentRepository.assignDocumentSubject(retry.documentId, retry.subjectId)) {
                is AppResult.Success -> {
                    loadSubjects()
                    _events.send(LibraryEvent.RefreshDocuments)
                    _events.send(LibraryEvent.ShowMessage("Đã gán môn học cho tài liệu."))
                }
                is AppResult.Error -> {
                    _events.send(LibraryEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // BS03: Document Quick Actions Sheet
    fun onOpenDocumentActions(document: DocumentItem) {
        val effective = _uiState.value.effectiveDocument(document)
        _uiState.update { it.copy(actionSheetDocument = effective) }
    }

    fun onDismissDocumentActions() {
        _uiState.update { it.copy(actionSheetDocument = null) }
    }

    // DG01: Rename Document Dialog
    fun onOpenRenameDialog(document: DocumentItem) {
        _uiState.update {
            it.copy(
                actionSheetDocument = null,
                renameDialog = RenameDialogState(
                    documentId = document.id,
                    title = document.title
                )
            )
        }
    }

    fun onDismissRenameDialog() {
        if (_uiState.value.renameDialog?.isSubmitting == true) return
        _uiState.update { it.copy(renameDialog = null) }
    }

    fun onRenameTitleChange(title: String) {
        _uiState.update { state ->
            state.copy(
                renameDialog = state.renameDialog?.copy(
                    title = title,
                    titleError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onConfirmRename() {
        val dialog = _uiState.value.renameDialog ?: return
        if (dialog.isSubmitting) return

        val error = DocumentValidation.validateTitle(dialog.title)
        if (error != null) {
            _uiState.update { state ->
                state.copy(renameDialog = dialog.copy(titleError = error))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(renameDialog = dialog.copy(isSubmitting = true, titleError = null, bannerError = null))
            }
            when (val result = documentRepository.renameDocument(dialog.documentId, dialog.title)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(renameDialog = null) }
                    _events.send(LibraryEvent.RefreshDocuments)
                    _events.send(LibraryEvent.ShowMessage("Đã đổi tên tài liệu thành công."))
                }
                is AppResult.Error -> {
                    val uiError = UiErrorMapper.map(result.error)
                    _uiState.update { state ->
                        state.copy(
                            renameDialog = state.renameDialog?.copy(
                                isSubmitting = false,
                                titleError = uiError.fieldErrors["title"],
                                bannerError = if (uiError.fieldErrors.containsKey("title")) null else uiError.message
                            )
                        )
                    }
                }
            }
        }
    }

    // BS04: Assign Subject Sheet
    fun onOpenAssignSubjectSheet(document: DocumentItem) {
        loadSubjects()
        _uiState.update {
            it.copy(
                actionSheetDocument = null,
                assignSubjectDocument = document
            )
        }
    }

    fun onDismissAssignSubjectSheet() {
        if (_uiState.value.isAssigningSubject) return
        _uiState.update { it.copy(assignSubjectDocument = null) }
    }

    fun onAssignSubjectSelected(subjectId: String?) {
        val document = _uiState.value.assignSubjectDocument ?: return
        if (_uiState.value.isAssigningSubject) return

        if (document.subjectId == subjectId) {
            _uiState.update { it.copy(assignSubjectDocument = null) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isAssigningSubject = true) }
            when (val result = documentRepository.assignDocumentSubject(document.id, subjectId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(assignSubjectDocument = null, isAssigningSubject = false) }
                    loadSubjects()
                    _events.send(LibraryEvent.RefreshDocuments)
                    val targetName = subjectId?.let { _uiState.value.subjectNameById[it] }
                    val msg = if (targetName != null) {
                        "Đã chuyển tài liệu sang môn \"$targetName\""
                    } else {
                        "Đã chuyển tài liệu về Chưa phân loại"
                    }
                    _events.send(LibraryEvent.ShowMessage(msg))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isAssigningSubject = false) }
                    _events.send(LibraryEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // DG02: Delete Document Dialog
    fun onRequestDeleteDocument(document: DocumentItem) {
        val effective = _uiState.value.effectiveDocument(document)
        if (effective.status == DocumentStatus.PROCESSING) {
            _uiState.update { it.copy(actionSheetDocument = null) }
            _events.trySend(
                LibraryEvent.ShowMessage("Không thể xóa tài liệu trong khi hệ thống đang xử lý.")
            )
            return
        }
        _uiState.update {
            it.copy(
                actionSheetDocument = null,
                deleteDialogDocument = effective
            )
        }
    }

    fun onDismissDeleteDialog() {
        if (_uiState.value.isDeletingDocument) return
        _uiState.update { it.copy(deleteDialogDocument = null) }
    }

    fun onConfirmDeleteDocument() {
        val target = _uiState.value.deleteDialogDocument ?: return
        if (_uiState.value.isDeletingDocument) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingDocument = true) }
            when (val result = documentRepository.deleteDocument(target.id)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            deleteDialogDocument = null,
                            isDeletingDocument = false,
                            statusOverlays = state.statusOverlays - target.id,
                            uploadedPollCounts = state.uploadedPollCounts - target.id
                        )
                    }
                    loadSubjects()
                    _events.send(LibraryEvent.RefreshDocuments)
                    _events.send(LibraryEvent.ShowMessage("Đã xóa tài liệu \"${target.title}\""))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(deleteDialogDocument = null, isDeletingDocument = false) }
                    _events.send(LibraryEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // POST /documents/{id}/process
    fun onTriggerProcess(document: DocumentItem) {
        if (document.id in _uiState.value.busyDocumentIds) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    actionSheetDocument = null,
                    busyDocumentIds = it.busyDocumentIds + document.id
                )
            }
            when (val result = documentRepository.triggerProcess(document.id)) {
                is AppResult.Success -> {
                    val ticket = result.data
                    _uiState.update { state ->
                        val updatedOverlay = DocumentStatusSnapshot(
                            documentId = document.id,
                            status = ticket.status,
                            errorMessage = null,
                            totalPages = document.totalPages,
                            totalChunks = document.totalChunks,
                            processingVersion = ticket.processingVersion,
                            processedAt = null,
                            updatedAt = document.updatedAt
                        )
                        state.copy(
                            busyDocumentIds = state.busyDocumentIds - document.id,
                            statusOverlays = state.statusOverlays + (document.id to updatedOverlay),
                            uploadedPollCounts = state.uploadedPollCounts - document.id
                        )
                    }
                    observedPendingDocIds = observedPendingDocIds + document.id
                    ensurePollingLoopState()
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(busyDocumentIds = it.busyDocumentIds - document.id) }
                    _events.send(LibraryEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // POST /documents/{id}/retry
    fun onRetryProcessing(document: DocumentItem) {
        if (document.id in _uiState.value.busyDocumentIds) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    actionSheetDocument = null,
                    busyDocumentIds = it.busyDocumentIds + document.id
                )
            }
            when (val result = documentRepository.retryProcessing(document.id)) {
                is AppResult.Success -> {
                    val ticket = result.data
                    _uiState.update { state ->
                        val updatedOverlay = DocumentStatusSnapshot(
                            documentId = document.id,
                            status = ticket.status,
                            errorMessage = null,
                            totalPages = document.totalPages,
                            totalChunks = 0,
                            processingVersion = ticket.processingVersion,
                            processedAt = null,
                            updatedAt = document.updatedAt
                        )
                        state.copy(
                            busyDocumentIds = state.busyDocumentIds - document.id,
                            statusOverlays = state.statusOverlays + (document.id to updatedOverlay)
                        )
                    }
                    observedPendingDocIds = observedPendingDocIds + document.id
                    ensurePollingLoopState()
                    _events.send(LibraryEvent.ShowMessage("Đang thử xử lý lại tài liệu..."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(busyDocumentIds = it.busyDocumentIds - document.id) }
                    _events.send(LibraryEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // Lifecycle-safe Polling API (called from LibraryScreen ON_START / ON_STOP)
    fun setPollingActive(active: Boolean) {
        isPollingActive = active
        ensurePollingLoopState()
    }

    fun updateObservedPendingDocuments(pendingIds: Set<String>) {
        observedPendingDocIds = pendingIds
        ensurePollingLoopState()
    }

    private fun trackNewlyUploadedDocument(documentId: String) {
        observedPendingDocIds = observedPendingDocIds + documentId
        ensurePollingLoopState()
    }

    private fun ensurePollingLoopState() {
        val shouldRun = isPollingActive && observedPendingDocIds.isNotEmpty()
        if (!shouldRun) {
            pollingJob?.cancel()
            pollingJob = null
            return
        }
        if (pollingJob?.isActive == true) return

        pollingJob = viewModelScope.launch {
            while (isActive && isPollingActive) {
                val targets = observedPendingDocIds
                    .filter { id ->
                        val overlayStatus = _uiState.value.statusOverlays[id]?.status
                        overlayStatus == null ||
                            overlayStatus == DocumentStatus.UPLOADED ||
                            overlayStatus == DocumentStatus.PROCESSING
                    }
                    .take(MAX_POLL_TARGETS_PER_TICK)

                if (targets.isEmpty()) {
                    pollingJob = null
                    return@launch
                }

                for (docId in targets) {
                    if (!isActive || !isPollingActive) break
                    if (!inFlightStatusPolls.add(docId)) continue
                    try {
                        pollSingleDocumentStatus(docId)
                    } finally {
                        inFlightStatusPolls.remove(docId)
                    }
                }

                delay(AppConfig.DOCUMENT_STATUS_POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun pollSingleDocumentStatus(documentId: String) {
        when (val result = documentRepository.getDocumentStatus(documentId)) {
            is AppResult.Success -> {
                val snapshot = result.data
                _uiState.update { state ->
                    val nextPollCounts = if (snapshot.status == DocumentStatus.UPLOADED) {
                        val current = state.uploadedPollCounts[documentId] ?: 0
                        state.uploadedPollCounts + (documentId to (current + 1))
                    } else {
                        state.uploadedPollCounts - documentId
                    }
                    state.copy(
                        statusOverlays = state.statusOverlays + (documentId to snapshot),
                        uploadedPollCounts = nextPollCounts
                    )
                }
                if (snapshot.status == DocumentStatus.READY || snapshot.status == DocumentStatus.FAILED) {
                    observedPendingDocIds = observedPendingDocIds - documentId
                }
            }
            is AppResult.Error -> {
                val apiError = result.error as? AppError.Api
                if (apiError?.httpStatus == 404) {
                    observedPendingDocIds = observedPendingDocIds - documentId
                }
            }
        }
    }

    companion object {
        private const val MAX_POLL_TARGETS_PER_TICK = 5
    }
}
