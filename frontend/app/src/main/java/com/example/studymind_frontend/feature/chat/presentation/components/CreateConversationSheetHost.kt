package com.example.studymind_frontend.feature.chat.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CreateConversationUiState(
    val isOpen: Boolean = false,
    val title: String = "",
    val titleError: String? = null,
    val studyMode: StudyMode = StudyMode.QA,
    val searchQuery: String = "",
    val subjectFilter: SubjectFilter = SubjectFilter.All,
    val subjects: List<Subject> = emptyList(),
    val documents: List<DocumentItem> = emptyList(),
    val selectedDocumentIds: List<String> = emptyList(),
    val isLoadingDocuments: Boolean = false,
    val loadError: String? = null,
    val isCreating: Boolean = false,
    val createError: String? = null
)

sealed interface CreateConversationEvent {
    data class ConversationCreated(val conversationId: String) : CreateConversationEvent
}

/**
 * Reusable Hilt ViewModel powering BS05 (Create Conversation Sheet) from S04, S06, and S07.
 */
@HiltViewModel
class CreateConversationViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val documentRepository: DocumentRepository,
    private val subjectRepository: SubjectRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateConversationUiState())
    val uiState: StateFlow<CreateConversationUiState> = _uiState.asStateFlow()

    private val _events = Channel<CreateConversationEvent>(Channel.BUFFERED)
    val events: Flow<CreateConversationEvent> = _events.receiveAsFlow()

    private var searchJob: Job? = null

    fun open(preselectedDocumentId: String? = null) {
        val initialIds = if (!preselectedDocumentId.isNullOrBlank()) listOf(preselectedDocumentId) else emptyList()
        _uiState.value = CreateConversationUiState(
            isOpen = true,
            selectedDocumentIds = initialIds
        )
        loadSubjects()
        loadDocuments()
    }

    fun dismiss() {
        if (_uiState.value.isCreating) return
        _uiState.update { it.copy(isOpen = false) }
    }

    fun onTitleChange(value: String) {
        _uiState.update { it.copy(title = value, titleError = null, createError = null) }
    }

    fun onStudyModeChange(mode: StudyMode) {
        _uiState.update { it.copy(studyMode = mode, createError = null) }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (query.isNotBlank()) delay(AppConfig.SEARCH_DEBOUNCE_MS)
            loadDocuments()
        }
    }

    fun onSubjectFilterChange(filter: SubjectFilter) {
        _uiState.update { it.copy(subjectFilter = filter) }
        loadDocuments()
    }

    fun onToggleDocument(documentId: String) {
        _uiState.update { state ->
            val current = state.selectedDocumentIds
            val next = if (documentId in current) {
                current - documentId
            } else if (current.size < ChatValidation.MAX_DOCUMENTS_PER_CONVERSATION) {
                current + documentId
            } else {
                current
            }
            state.copy(selectedDocumentIds = next, createError = null)
        }
    }

    fun loadDocuments() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDocuments = true, loadError = null) }
            val state = _uiState.value
            val result = documentRepository.getDocumentsForPicker(
                DocumentQuery(
                    keyword = state.searchQuery,
                    subjectFilter = state.subjectFilter
                )
            )
            when (result) {
                is AppResult.Success -> _uiState.update {
                    it.copy(documents = result.data, isLoadingDocuments = false, loadError = null)
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoadingDocuments = false, loadError = UiErrorMapper.map(result.error).message)
                }
            }
        }
    }

    private fun loadSubjects() {
        viewModelScope.launch {
            val result = subjectRepository.getAllSubjects()
            if (result is AppResult.Success) {
                _uiState.update { it.copy(subjects = result.data) }
            }
        }
    }

    fun onConfirmCreate() {
        val state = _uiState.value
        if (state.isCreating) return

        val titleError = ChatValidation.validateOptionalCreateTitle(state.title)
        val selectionError = ChatValidation.validateSelectedDocumentIds(state.selectedDocumentIds)
        if (titleError != null || selectionError != null) {
            _uiState.update { it.copy(titleError = titleError, createError = selectionError) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCreating = true, titleError = null, createError = null) }
            when (val result = chatRepository.createConversation(state.selectedDocumentIds, state.title, state.studyMode)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isCreating = false, isOpen = false) }
                    _events.send(CreateConversationEvent.ConversationCreated(result.data.id))
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isCreating = false, createError = UiErrorMapper.map(result.error).message)
                    }
                }
            }
        }
    }
}

/**
 * Drop-in composable host rendering BS05 whenever [viewModel]'s `isOpen` is true.
 */
@Composable
fun CreateConversationSheetHost(
    onConversationCreated: (conversationId: String) -> Unit,
    viewModel: CreateConversationViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CreateConversationEvent.ConversationCreated ->
                    onConversationCreated(event.conversationId)
            }
        }
    }

    if (state.isOpen) {
        MultiDocumentPickerBottomSheet(
            sheetTitle = "Tạo hội thoại mới",
            confirmLabel = "Bắt đầu hội thoại",
            documents = state.documents,
            subjects = state.subjects,
            selectedDocumentIds = state.selectedDocumentIds,
            searchQuery = state.searchQuery,
            subjectFilter = state.subjectFilter,
            isLoadingDocuments = state.isLoadingDocuments,
            loadError = state.loadError,
            isSubmitting = state.isCreating,
            submitError = state.createError,
            showTitleInput = true,
            conversationTitle = state.title,
            titleError = state.titleError,
            onTitleChange = viewModel::onTitleChange,
            showStudyModeSelector = true,
            selectedStudyMode = state.studyMode,
            onStudyModeChange = viewModel::onStudyModeChange,
            onSearchQueryChange = viewModel::onSearchQueryChange,
            onSubjectFilterChange = viewModel::onSubjectFilterChange,
            onToggleDocument = viewModel::onToggleDocument,
            onRetryLoad = viewModel::loadDocuments,
            onConfirm = viewModel::onConfirmCreate,
            onDismiss = viewModel::dismiss
        )
    }
}
