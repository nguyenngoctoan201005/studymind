package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentSummary
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.document.domain.repository.DocumentSummaryRepository
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.feature.document.presentation.library.RenameDialogState
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import com.example.studymind_frontend.ui.navigation.DocumentDetailTab
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DocumentDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val documentRepository: DocumentRepository,
    private val summaryRepository: DocumentSummaryRepository,
    private val subjectRepository: SubjectRepository,
    private val noteRepository: NoteRepository
) : ViewModel() {

    private val route: StudyMindRoute.DocumentDetail = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.DocumentDetail>()
    }.getOrElse {
        StudyMindRoute.DocumentDetail(
            documentId = savedStateHandle.get<String>("documentId").orEmpty(),
            initialTab = savedStateHandle.get<DocumentDetailTab>("initialTab") ?: DocumentDetailTab.PDF,
            initialPage = savedStateHandle.get<Int>("initialPage")
        )
    }

    private val _uiState = MutableStateFlow(
        DocumentDetailUiState(
            documentId = route.documentId,
            selectedTab = route.initialTab,
            initialPage = route.initialPage
        )
    )
    val uiState: StateFlow<DocumentDetailUiState> = _uiState.asStateFlow()

    private val _events = Channel<DocumentDetailEvent>(Channel.BUFFERED)
    val events: Flow<DocumentDetailEvent> = _events.receiveAsFlow()

    private var isPollingActive = false
    private var statusPollingJob: Job? = null
    private var pdfLoadJob: Job? = null
    private var lastSyncedReadPage: Int? = null
    private var didAutoResumeNotice = false

    init {
        loadInitialData()
    }

    fun loadInitialData() {
        loadSubjects()
        loadDocumentDetail()
        loadBookmarksAndNotes()
    }

    private fun loadSubjects() {
        viewModelScope.launch {
            val result = subjectRepository.getAllSubjects()
            if (result is AppResult.Success) {
                _uiState.update { it.copy(subjects = result.data) }
            }
        }
    }

    private fun loadDocumentDetail() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDocument = true, documentError = null) }
            when (val result = documentRepository.getDocumentDetail(route.documentId)) {
                is AppResult.Success -> {
                    val doc = result.data
                    val resolvedInitialPage = _uiState.value.initialPage ?: doc.lastReadPage?.takeIf { it > 1 }
                    val shouldNotifyResume = _uiState.value.initialPage == null &&
                        doc.lastReadPage != null &&
                        doc.lastReadPage > 1 &&
                        !didAutoResumeNotice
                    if (shouldNotifyResume) {
                        didAutoResumeNotice = true
                    }
                    lastSyncedReadPage = doc.lastReadPage

                    _uiState.update {
                        it.copy(
                            isLoadingDocument = false,
                            document = doc,
                            initialPage = resolvedInitialPage,
                            documentError = null
                        )
                    }
                    if (shouldNotifyResume) {
                        _events.send(DocumentDetailEvent.ShowMessage("Tiếp tục đọc từ Trang ${doc.lastReadPage}."))
                    }
                    if (doc.sourceFormat == DocumentSourceFormat.PDF) {
                        loadPdfPreview(forceRefresh = false)
                    } else {
                        loadStructuredPages()
                    }

                    if (doc.status != DocumentStatus.READY) {
                        fetchDocumentStatusOnce()
                        ensureStatusPolling()
                    }
                    if (_uiState.value.selectedTab == DocumentDetailTab.SUMMARY) {
                        loadSummaryFromDb(_uiState.value.summaryTab.selectedType)
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingDocument = false,
                            documentError = UiErrorMapper.map(result.error).message
                        )
                    }
                }
            }
        }
    }

    fun onSelectTab(tab: DocumentDetailTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == DocumentDetailTab.SUMMARY) {
            val summaryState = _uiState.value.summaryTab
            if (summaryState.selectedType !in summaryState.loadedTypes && !summaryState.isLoadingFromDb) {
                loadSummaryFromDb(summaryState.selectedType)
            }
        } else if (tab == DocumentDetailTab.NOTES && !_uiState.value.notesTab.loadedOnce) {
            loadBookmarksAndNotes()
        }
    }

    // --- Group 2: Reading Progress, Bookmarks & Study Notes ---

    fun onPdfPageSettled(pageNumber: Int) {
        val doc = _uiState.value.document ?: return
        if (pageNumber < 1 || lastSyncedReadPage == pageNumber) return
        val maxPages = doc.totalPages
        if (maxPages != null && maxPages > 0 && pageNumber > maxPages) return

        lastSyncedReadPage = pageNumber
        viewModelScope.launch {
            when (val res = documentRepository.updateReadingProgress(doc.id, pageNumber)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(document = res.data) }
                    _events.send(DocumentDetailEvent.NotifyLibraryChanged)
                }
                is AppResult.Error -> {
                    // Silent background failure; allow retry on next page change
                    lastSyncedReadPage = null
                }
            }
        }
    }

    fun onJumpToPdfPage(pageNumber: Int) {
        _uiState.update {
            it.copy(
                selectedTab = DocumentDetailTab.PDF,
                initialPage = pageNumber,
                pdfJumpTrigger = it.pdfJumpTrigger + 1
            )
        }
    }

    fun loadBookmarksAndNotes() {
        viewModelScope.launch {
            _uiState.update { it.copy(notesTab = it.notesTab.copy(isLoading = true, errorMessage = null)) }
            coroutineScope {
                val bmDeferred = async { noteRepository.listBookmarks(route.documentId) }
                val notesDeferred = async { noteRepository.listNotes(documentId = route.documentId) }
                val bmRes = bmDeferred.await()
                val notesRes = notesDeferred.await()

                val err = (bmRes as? AppResult.Error)?.let { UiErrorMapper.map(it.error).message }
                    ?: (notesRes as? AppResult.Error)?.let { UiErrorMapper.map(it.error).message }

                _uiState.update { state ->
                    state.copy(
                        notesTab = state.notesTab.copy(
                            isLoading = false,
                            loadedOnce = true,
                            errorMessage = err,
                            bookmarks = (bmRes as? AppResult.Success)?.data ?: state.notesTab.bookmarks,
                            notes = (notesRes as? AppResult.Success)?.data ?: state.notesTab.notes
                        )
                    )
                }
            }
        }
    }

    fun onToggleBookmarkOnPage(pageNumber: Int) {
        val existing = _uiState.value.notesTab.bookmarks.firstOrNull { it.pageNumber == pageNumber }
        _uiState.update {
            it.copy(
                bookmarkDialogPage = pageNumber,
                bookmarkDialogInitialLabel = existing?.label,
                bookmarkDialogIsExisting = existing != null
            )
        }
    }

    fun onOpenEditBookmarkDialog(bookmark: DocumentBookmark) {
        _uiState.update {
            it.copy(
                bookmarkDialogPage = bookmark.pageNumber,
                bookmarkDialogInitialLabel = bookmark.label,
                bookmarkDialogIsExisting = true
            )
        }
    }

    fun onDismissBookmarkDialog() {
        if (_uiState.value.isSavingBookmark) return
        _uiState.update {
            it.copy(
                bookmarkDialogPage = null,
                bookmarkDialogInitialLabel = null,
                bookmarkDialogIsExisting = false
            )
        }
    }

    fun onConfirmBookmarkLabel(label: String?) {
        val page = _uiState.value.bookmarkDialogPage ?: return
        val wasExisting = _uiState.value.bookmarkDialogIsExisting
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingBookmark = true) }
            when (val res = noteRepository.upsertBookmark(route.documentId, page, label)) {
                is AppResult.Success -> {
                    _uiState.update { s ->
                        val updated = (s.notesTab.bookmarks.filterNot { it.pageNumber == page } + res.data)
                            .sortedBy { it.pageNumber }
                        s.copy(
                            isSavingBookmark = false,
                            bookmarkDialogPage = null,
                            bookmarkDialogInitialLabel = null,
                            bookmarkDialogIsExisting = false,
                            notesTab = s.notesTab.copy(bookmarks = updated)
                        )
                    }
                    val msg = if (wasExisting) "Đã cập nhật đánh dấu Trang $page." else "Đã đánh dấu Trang $page."
                    _events.send(DocumentDetailEvent.ShowMessage(msg))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSavingBookmark = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onRemoveBookmarkFromDialog() {
        val page = _uiState.value.bookmarkDialogPage ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingBookmark = true) }
            when (val res = noteRepository.deleteBookmarkByPage(route.documentId, page)) {
                is AppResult.Success -> {
                    _uiState.update { s ->
                        s.copy(
                            isSavingBookmark = false,
                            bookmarkDialogPage = null,
                            bookmarkDialogInitialLabel = null,
                            bookmarkDialogIsExisting = false,
                            notesTab = s.notesTab.copy(bookmarks = s.notesTab.bookmarks.filterNot { it.pageNumber == page })
                        )
                    }
                    _events.send(DocumentDetailEvent.ShowMessage("Đã bỏ đánh dấu Trang $page."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSavingBookmark = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onDeleteBookmark(bookmark: DocumentBookmark) {
        viewModelScope.launch {
            when (val res = noteRepository.deleteBookmark(route.documentId, bookmark.id)) {
                is AppResult.Success -> {
                    _uiState.update { s ->
                        s.copy(notesTab = s.notesTab.copy(bookmarks = s.notesTab.bookmarks.filterNot { it.id == bookmark.id }))
                    }
                    _events.send(DocumentDetailEvent.ShowMessage("Đã xóa đánh dấu Trang ${bookmark.pageNumber}."))
                }
                is AppResult.Error -> _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }

    fun onOpenCreateNoteSheet(prefillPageNumber: Int? = null) {
        _uiState.update {
            it.copy(
                showNoteEditorSheet = true,
                noteEditorInitialPage = prefillPageNumber,
                editingNote = null,
                noteEditorError = null
            )
        }
    }

    fun onOpenEditNoteSheet(note: StudyNote) {
        _uiState.update {
            it.copy(
                showNoteEditorSheet = true,
                noteEditorInitialPage = note.pageNumber,
                editingNote = note,
                noteEditorError = null
            )
        }
    }

    fun onDismissNoteEditor() {
        if (_uiState.value.isSavingNote) return
        _uiState.update {
            it.copy(
                showNoteEditorSheet = false,
                noteEditorInitialPage = null,
                editingNote = null,
                noteEditorError = null
            )
        }
    }

    fun onSaveNote(
        title: String,
        content: String,
        pageNumber: Int?,
        colorTag: NoteColorTag,
        isPinned: Boolean
    ) {
        val editing = _uiState.value.editingNote
        val doc = _uiState.value.document
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingNote = true, noteEditorError = null) }
            val result = if (editing == null) {
                noteRepository.createNote(
                    title = title,
                    content = content,
                    documentId = route.documentId,
                    subjectId = doc?.subjectId,
                    pageNumber = pageNumber,
                    colorTag = colorTag,
                    isPinned = isPinned
                )
            } else {
                noteRepository.updateNote(
                    noteId = editing.id,
                    title = title,
                    content = content,
                    colorTag = colorTag,
                    isPinned = isPinned,
                    pageNumber = pageNumber
                )
            }
            when (result) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSavingNote = false,
                            showNoteEditorSheet = false,
                            noteEditorInitialPage = null,
                            editingNote = null,
                            noteEditorError = null
                        )
                    }
                    _events.send(DocumentDetailEvent.ShowMessage(if (editing == null) "Đã lưu ghi chú." else "Đã cập nhật ghi chú."))
                    loadBookmarksAndNotes()
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSavingNote = false,
                            noteEditorError = UiErrorMapper.map(result.error).message
                        )
                    }
                }
            }
        }
    }

    fun onSaveSummaryAsNote(summary: DocumentSummary) {
        if (_uiState.value.isSavingNote) return
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingNote = true) }
            val title = "${summary.summaryType.label}: ${doc.title}".take(200)
            when (val res = noteRepository.createNote(
                title = title,
                content = summary.content,
                documentId = doc.id,
                subjectId = doc.subjectId,
                colorTag = NoteColorTag.PURPLE
            )) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSavingNote = false) }
                    _events.send(DocumentDetailEvent.ShowMessage("Đã lưu bản \"${summary.summaryType.label}\" vào tab Ghi chú."))
                    loadBookmarksAndNotes()
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSavingNote = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onTogglePinNote(note: StudyNote) {
        viewModelScope.launch {
            when (val res = noteRepository.updateNote(noteId = note.id, isPinned = !note.isPinned)) {
                is AppResult.Success -> loadBookmarksAndNotes()
                is AppResult.Error -> _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }

    fun onDeleteNote(note: StudyNote) {
        viewModelScope.launch {
            when (val res = noteRepository.deleteNote(note.id)) {
                is AppResult.Success -> {
                    _uiState.update { s ->
                        s.copy(notesTab = s.notesTab.copy(notes = s.notesTab.notes.filterNot { it.id == note.id }))
                    }
                    _events.send(DocumentDetailEvent.ShowMessage("Đã xóa ghi chú."))
                }
                is AppResult.Error -> _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }

    // --- Tab 1: PDF Preview, Structured Office Pages & Download ---

    fun loadStructuredPages() {
        val doc = _uiState.value.document ?: return
        if (doc.status == DocumentStatus.UPLOADED || doc.status == DocumentStatus.PROCESSING) {
            _uiState.update { it.copy(structuredPagesState = StructuredPagesUiState.Loading) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(structuredPagesState = StructuredPagesUiState.Loading) }
            when (val result = documentRepository.getDocumentPages(doc.id)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(structuredPagesState = StructuredPagesUiState.Ready(result.data.pages))
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            structuredPagesState = StructuredPagesUiState.Error(
                                UiErrorMapper.map(result.error).message
                            )
                        )
                    }
                }
            }
        }
    }

    fun loadPdfPreview(forceRefresh: Boolean = false) {
        val doc = _uiState.value.document ?: return
        pdfLoadJob?.cancel()
        pdfLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(pdfState = PdfLoadUiState.Loading(0f)) }
            val result = documentRepository.getOrFetchPreviewPdf(
                documentId = doc.id,
                processingVersion = doc.processingVersion,
                forceRefresh = forceRefresh,
                onProgress = { progress ->
                    _uiState.update { state ->
                        if (state.pdfState is PdfLoadUiState.Loading) {
                            state.copy(pdfState = PdfLoadUiState.Loading(progress))
                        } else {
                            state
                        }
                    }
                }
            )
            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(pdfState = PdfLoadUiState.Ready(result.data)) }
                }
                is AppResult.Error -> {
                    val apiErr = result.error as? AppError.Api
                    val isMissing = apiErr?.errorCode == ApiErrorCode.FILE_NOT_FOUND
                    _uiState.update {
                        it.copy(
                            pdfState = PdfLoadUiState.Error(
                                message = UiErrorMapper.map(result.error).message,
                                isFileMissing = isMissing
                            )
                        )
                    }
                }
            }
        }
    }

    fun onDownloadPdf() {
        val doc = _uiState.value.document ?: return
        if (_uiState.value.isDownloadingPdf) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDownloadingPdf = true) }
            when (val result = documentRepository.downloadPdfToDevice(doc.id, doc.fileName)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isDownloadingPdf = false) }
                    _events.send(
                        DocumentDetailEvent.ShowMessage("Đã tải xuống: ${result.data.savedLocationDescription}")
                    )
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isDownloadingPdf = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // --- Tab 2: AI Summary (GET / POST / DELETE) ---

    fun onSelectSummaryType(type: SummaryType) {
        val current = _uiState.value.summaryTab
        if (current.isGenerating) return

        _uiState.update { state ->
            state.copy(
                summaryTab = state.summaryTab.copy(
                    selectedType = type,
                    loadError = null,
                    generateError = null,
                    isIndeterminateTimeout = false
                )
            )
        }
        // Only calls read-only GET /summary (never invokes LLM on tab/segment switch)
        loadSummaryFromDb(type)
    }

    fun retryLoadCurrentSummary() {
        loadSummaryFromDb(_uiState.value.summaryTab.selectedType)
    }

    private fun loadSummaryFromDb(type: SummaryType) {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    summaryTab = state.summaryTab.copy(
                        isLoadingFromDb = true,
                        loadError = null
                    )
                )
            }

            when (val result = summaryRepository.getSummary(route.documentId, type)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            summaryTab = state.summaryTab.copy(
                                isLoadingFromDb = false,
                                cachedSummaries = state.summaryTab.cachedSummaries + (type to result.data),
                                loadedTypes = state.summaryTab.loadedTypes + type,
                                loadError = null
                            )
                        )
                    }
                }
                is AppResult.Error -> {
                    val apiError = result.error as? AppError.Api
                    if (apiError?.errorCode == ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND) {
                        _uiState.update { state ->
                            state.copy(
                                summaryTab = state.summaryTab.copy(
                                    isLoadingFromDb = false,
                                    cachedSummaries = state.summaryTab.cachedSummaries + (type to null),
                                    loadedTypes = state.summaryTab.loadedTypes + type,
                                    loadError = null
                                )
                            )
                        }
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                summaryTab = state.summaryTab.copy(
                                    isLoadingFromDb = false,
                                    loadError = UiErrorMapper.map(result.error).message
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun onGenerateSummary(regenerate: Boolean) {
        val doc = _uiState.value.document ?: return
        val summaryState = _uiState.value.summaryTab
        if (summaryState.isGenerating || doc.status != DocumentStatus.READY) return

        val targetType = summaryState.selectedType
        val previousSummary = summaryState.cachedSummaries[targetType]

        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    summaryTab = state.summaryTab.copy(
                        isGenerating = true,
                        generatingType = targetType,
                        generateError = null,
                        loadError = null,
                        isIndeterminateTimeout = false
                    )
                )
            }

            when (val result = summaryRepository.generateSummary(doc.id, targetType, regenerate)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            summaryTab = state.summaryTab.copy(
                                isGenerating = false,
                                generatingType = null,
                                cachedSummaries = state.summaryTab.cachedSummaries + (targetType to result.data),
                                loadedTypes = state.summaryTab.loadedTypes + targetType,
                                generateError = null,
                                isIndeterminateTimeout = false
                            )
                        )
                    }
                }
                is AppResult.Error -> {
                    val error = result.error
                    if (error is AppError.Timeout && error.isIndeterminateState) {
                        // Never auto-retry POST on AI timeout: reconcile persisted state via GET /summary first.
                        reconcileSummaryAfterTimeout(targetType, previousSummary)
                    } else {
                        // Preserve any existing summary content on failure (503 / 409 / 422 / network)
                        _uiState.update { state ->
                            state.copy(
                                summaryTab = state.summaryTab.copy(
                                    isGenerating = false,
                                    generatingType = null,
                                    generateError = UiErrorMapper.map(error).message,
                                    isIndeterminateTimeout = false
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun reconcileSummaryAfterTimeout(
        targetType: SummaryType,
        previousSummary: com.example.studymind_frontend.feature.document.domain.model.DocumentSummary?
    ) {
        when (val synced = summaryRepository.getSummary(route.documentId, targetType)) {
            is AppResult.Success -> {
                val latest = synced.data
                val isUpdated = previousSummary == null ||
                    latest.updatedAt != previousSummary.updatedAt ||
                    latest.processingVersion != previousSummary.processingVersion ||
                    latest.content != previousSummary.content

                if (isUpdated) {
                    _uiState.update { state ->
                        state.copy(
                            summaryTab = state.summaryTab.copy(
                                isGenerating = false,
                                generatingType = null,
                                cachedSummaries = state.summaryTab.cachedSummaries + (targetType to latest),
                                loadedTypes = state.summaryTab.loadedTypes + targetType,
                                generateError = null,
                                isIndeterminateTimeout = false
                            )
                        )
                    }
                    _events.send(DocumentDetailEvent.ShowMessage("Đã đồng bộ bản tóm tắt mới từ máy chủ."))
                    return
                }
            }
            is AppResult.Error -> Unit
        }

        _uiState.update { state ->
            state.copy(
                summaryTab = state.summaryTab.copy(
                    isGenerating = false,
                    generatingType = null,
                    generateError = "Quá thời gian chờ phản hồi và chưa thấy bản tóm tắt mới trên máy chủ. Yêu cầu cũ có thể vẫn đang xử lý — hãy kiểm tra lại sau ít giây hoặc thử lại.",
                    isIndeterminateTimeout = true
                )
            )
        }
    }

    // DG05: Delete Summary
    fun onRequestDeleteSummary() {
        if (_uiState.value.summaryTab.isGenerating) return
        if (_uiState.value.summaryTab.currentSummary == null) return
        _uiState.update { it.copy(showDeleteSummaryDialog = true) }
    }

    fun onDismissDeleteSummaryDialog() {
        if (_uiState.value.isDeletingSummary) return
        _uiState.update { it.copy(showDeleteSummaryDialog = false) }
    }

    fun onConfirmDeleteSummary(scope: DeleteSummaryScope) {
        if (_uiState.value.isDeletingSummary) return
        val currentType = _uiState.value.summaryTab.selectedType
        val deleteParam = when (scope) {
            DeleteSummaryScope.CURRENT_TYPE_ONLY -> currentType
            DeleteSummaryScope.ALL_TYPES -> null
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingSummary = true) }
            when (val result = summaryRepository.deleteSummary(route.documentId, deleteParam)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val nextCache = if (deleteParam == null) {
                            emptyMap()
                        } else {
                            state.summaryTab.cachedSummaries + (deleteParam to null)
                        }
                        val nextLoaded = if (deleteParam == null) {
                            setOf(currentType)
                        } else {
                            state.summaryTab.loadedTypes + deleteParam
                        }
                        state.copy(
                            showDeleteSummaryDialog = false,
                            isDeletingSummary = false,
                            summaryTab = state.summaryTab.copy(
                                cachedSummaries = nextCache,
                                loadedTypes = nextLoaded,
                                generateError = null,
                                loadError = null
                            )
                        )
                    }
                    val msg = if (deleteParam == null) {
                        "Đã xóa toàn bộ bản tóm tắt của tài liệu."
                    } else {
                        "Đã xóa bản tóm tắt \"${deleteParam.label}\"."
                    }
                    _events.send(DocumentDetailEvent.ShowMessage(msg))
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(showDeleteSummaryDialog = false, isDeletingSummary = false)
                    }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    // --- Lifecycle-safe Status Polling & Process / Retry ---

    fun setPollingActive(active: Boolean) {
        isPollingActive = active
        ensureStatusPolling()
    }

    fun onTriggerProcess() {
        val doc = _uiState.value.document ?: return
        if (_uiState.value.isProcessingActionBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingActionBusy = true) }
            when (val result = documentRepository.triggerProcess(doc.id)) {
                is AppResult.Success -> {
                    val ticket = result.data
                    _uiState.update { state ->
                        state.copy(
                            isProcessingActionBusy = false,
                            document = state.document?.copy(
                                status = ticket.status,
                                processingVersion = ticket.processingVersion
                            ),
                            statusErrorMessage = null,
                            uploadedPollCount = 0
                        )
                    }
                    ensureStatusPolling()
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isProcessingActionBusy = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    fun onRetryProcessing() {
        val doc = _uiState.value.document ?: return
        if (_uiState.value.isProcessingActionBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingActionBusy = true) }
            when (val result = documentRepository.retryProcessing(doc.id)) {
                is AppResult.Success -> {
                    val ticket = result.data
                    _uiState.update { state ->
                        state.copy(
                            isProcessingActionBusy = false,
                            document = state.document?.copy(
                                status = ticket.status,
                                processingVersion = ticket.processingVersion
                            ),
                            statusErrorMessage = null
                        )
                    }
                    ensureStatusPolling()
                    _events.send(DocumentDetailEvent.ShowMessage("Đang thử xử lý lại tài liệu..."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isProcessingActionBusy = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    private fun ensureStatusPolling() {
        val status = _uiState.value.document?.status
        val needsPolling = isPollingActive && (status == DocumentStatus.UPLOADED || status == DocumentStatus.PROCESSING)
        if (!needsPolling) {
            statusPollingJob?.cancel()
            statusPollingJob = null
            return
        }
        if (statusPollingJob?.isActive == true) return

        statusPollingJob = viewModelScope.launch {
            while (isActive && isPollingActive) {
                fetchDocumentStatusOnce()
                val latestStatus = _uiState.value.document?.status
                if (latestStatus != DocumentStatus.UPLOADED && latestStatus != DocumentStatus.PROCESSING) {
                    statusPollingJob = null
                    return@launch
                }
                delay(AppConfig.DOCUMENT_STATUS_POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun fetchDocumentStatusOnce() {
        when (val result = documentRepository.getDocumentStatus(route.documentId)) {
            is AppResult.Success -> {
                val snapshot = result.data
                val previousStatus = _uiState.value.document?.status
                _uiState.update { state ->
                    val nextCount = if (snapshot.status == DocumentStatus.UPLOADED) {
                        state.uploadedPollCount + 1
                    } else {
                        0
                    }
                    state.copy(
                        document = state.document?.copy(
                            status = snapshot.status,
                            totalPages = snapshot.totalPages ?: state.document.totalPages,
                            totalChunks = snapshot.totalChunks,
                            processingVersion = snapshot.processingVersion,
                            processedAt = snapshot.processedAt,
                            updatedAt = snapshot.updatedAt
                        ),
                        statusErrorMessage = snapshot.errorMessage,
                        uploadedPollCount = nextCount
                    )
                }
                if (previousStatus != snapshot.status &&
                    (snapshot.status == DocumentStatus.READY || snapshot.status == DocumentStatus.FAILED)
                ) {
                    _events.send(DocumentDetailEvent.NotifyLibraryChanged)
                    // If currently on Summary tab and doc just turned READY, refresh DB summary status
                    if (snapshot.status == DocumentStatus.READY) {
                        if (_uiState.value.document?.sourceFormat != DocumentSourceFormat.PDF) {
                            loadStructuredPages()
                        }
                        if (_uiState.value.selectedTab == DocumentDetailTab.SUMMARY) {
                            loadSummaryFromDb(_uiState.value.summaryTab.selectedType)
                        }
                    }
                }
            }
            is AppResult.Error -> Unit
        }
    }

    // --- Reused Document Actions: DG01 Rename, BS04 Assign Subject, DG02 Delete ---

    fun onOpenRenameDialog() {
        val doc = _uiState.value.document ?: return
        _uiState.update {
            it.copy(renameDialog = RenameDialogState(documentId = doc.id, title = doc.title))
        }
    }

    fun onDismissRenameDialog() {
        if (_uiState.value.renameDialog?.isSubmitting == true) return
        _uiState.update { it.copy(renameDialog = null) }
    }

    fun onRenameTitleChange(title: String) {
        _uiState.update { state ->
            state.copy(renameDialog = state.renameDialog?.copy(title = title, titleError = null, bannerError = null))
        }
    }

    fun onConfirmRename() {
        val dialog = _uiState.value.renameDialog ?: return
        if (dialog.isSubmitting) return
        val err = DocumentValidation.validateTitle(dialog.title)
        if (err != null) {
            _uiState.update { state -> state.copy(renameDialog = dialog.copy(titleError = err)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { state -> state.copy(renameDialog = dialog.copy(isSubmitting = true)) }
            when (val result = documentRepository.renameDocument(dialog.documentId, dialog.title)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        state.copy(document = result.data, renameDialog = null)
                    }
                    _events.send(DocumentDetailEvent.NotifyLibraryChanged)
                    _events.send(DocumentDetailEvent.ShowMessage("Đã đổi tên tài liệu."))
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

    fun onOpenAssignSubjectSheet() {
        loadSubjects()
        _uiState.update { it.copy(showAssignSubjectSheet = true) }
    }

    fun onDismissAssignSubjectSheet() {
        if (_uiState.value.isAssigningSubject) return
        _uiState.update { it.copy(showAssignSubjectSheet = false) }
    }

    fun onAssignSubjectSelected(subjectId: String?) {
        val doc = _uiState.value.document ?: return
        if (_uiState.value.isAssigningSubject) return
        if (doc.subjectId == subjectId) {
            _uiState.update { it.copy(showAssignSubjectSheet = false) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isAssigningSubject = true) }
            when (val result = documentRepository.assignDocumentSubject(doc.id, subjectId)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            document = result.data,
                            showAssignSubjectSheet = false,
                            isAssigningSubject = false
                        )
                    }
                    loadSubjects()
                    _events.send(DocumentDetailEvent.NotifyLibraryChanged)
                    _events.send(DocumentDetailEvent.ShowMessage("Đã cập nhật môn học cho tài liệu."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isAssigningSubject = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    fun onRequestDeleteDocument() {
        val doc = _uiState.value.document ?: return
        if (doc.status == DocumentStatus.PROCESSING) {
            _events.trySend(
                DocumentDetailEvent.ShowMessage("Không thể xóa tài liệu trong khi hệ thống đang xử lý.")
            )
            return
        }
        _uiState.update { it.copy(showDeleteDocumentDialog = true) }
    }

    fun onDismissDeleteDocumentDialog() {
        if (_uiState.value.isDeletingDocument) return
        _uiState.update { it.copy(showDeleteDocumentDialog = false) }
    }

    fun onConfirmDeleteDocument() {
        val doc = _uiState.value.document ?: return
        if (_uiState.value.isDeletingDocument) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeletingDocument = true) }
            when (val result = documentRepository.deleteDocument(doc.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(showDeleteDocumentDialog = false, isDeletingDocument = false) }
                    _events.send(DocumentDetailEvent.NotifyLibraryChanged)
                    _events.send(DocumentDetailEvent.ShowMessage("Đã xóa tài liệu \"${doc.title}\""))
                    _events.send(DocumentDetailEvent.NavigateBackAfterDelete)
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(showDeleteDocumentDialog = false, isDeletingDocument = false) }
                    _events.send(DocumentDetailEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }
}
