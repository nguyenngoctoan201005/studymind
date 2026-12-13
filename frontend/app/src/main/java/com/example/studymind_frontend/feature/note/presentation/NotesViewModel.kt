package com.example.studymind_frontend.feature.note.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NotesUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val notes: List<StudyNote> = emptyList(),
    val subjects: List<Subject> = emptyList(),
    val searchQuery: String = "",
    val selectedSubjectId: String? = null,
    val selectedColorTag: NoteColorTag? = null,
    val showCreateSheet: Boolean = false,
    val editingNote: StudyNote? = null,
    val isSavingNote: Boolean = false,
    val editorError: String? = null
)

sealed interface NotesEvent {
    data class ShowMessage(val message: String) : NotesEvent
}

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val noteRepository: NoteRepository,
    private val subjectRepository: SubjectRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotesUiState())
    val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

    private val _events = Channel<NotesEvent>(Channel.BUFFERED)
    val events: Flow<NotesEvent> = _events.receiveAsFlow()

    private var searchJob: Job? = null

    init {
        loadSubjects()
        loadNotes(isRefresh = false)
    }

    private fun loadSubjects() {
        viewModelScope.launch {
            val res = subjectRepository.getAllSubjects()
            if (res is AppResult.Success) {
                _uiState.update { it.copy(subjects = res.data) }
            }
        }
    }

    fun loadNotes(isRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.notes.isEmpty(),
                    isRefreshing = isRefresh,
                    errorMessage = null
                )
            }
            val s = _uiState.value
            when (val res = noteRepository.listNotes(
                subjectId = s.selectedSubjectId,
                colorTag = s.selectedColorTag,
                query = s.searchQuery
            )) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        notes = res.data,
                        errorMessage = null
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = UiErrorMapper.map(res.error).message
                    )
                }
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (query.isNotBlank()) delay(AppConfig.SEARCH_DEBOUNCE_MS)
            loadNotes(isRefresh = true)
        }
    }

    fun onSelectSubjectFilter(subjectId: String?) {
        _uiState.update { it.copy(selectedSubjectId = subjectId) }
        loadNotes(isRefresh = true)
    }

    fun onSelectColorFilter(tag: NoteColorTag?) {
        _uiState.update { it.copy(selectedColorTag = if (it.selectedColorTag == tag) null else tag) }
        loadNotes(isRefresh = true)
    }

    fun onOpenCreateSheet() {
        _uiState.update { it.copy(showCreateSheet = true, editingNote = null, editorError = null) }
    }

    fun onOpenEditSheet(note: StudyNote) {
        _uiState.update { it.copy(editingNote = note, showCreateSheet = false, editorError = null) }
    }

    fun onDismissEditor() {
        if (_uiState.value.isSavingNote) return
        _uiState.update { it.copy(showCreateSheet = false, editingNote = null, editorError = null) }
    }

    fun onSaveNote(
        title: String,
        content: String,
        pageNumber: Int?,
        colorTag: NoteColorTag,
        isPinned: Boolean
    ) {
        val editing = _uiState.value.editingNote
        val subjectId = _uiState.value.selectedSubjectId
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingNote = true, editorError = null) }
            val result = if (editing == null) {
                noteRepository.createNote(
                    title = title,
                    content = content,
                    subjectId = subjectId,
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
                            showCreateSheet = false,
                            editingNote = null,
                            editorError = null
                        )
                    }
                    _events.send(NotesEvent.ShowMessage(if (editing == null) "Đã lưu ghi chú mới." else "Đã cập nhật ghi chú."))
                    loadNotes(isRefresh = true)
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSavingNote = false,
                            editorError = UiErrorMapper.map(result.error).message
                        )
                    }
                }
            }
        }
    }

    fun onTogglePin(note: StudyNote) {
        viewModelScope.launch {
            when (val res = noteRepository.updateNote(noteId = note.id, isPinned = !note.isPinned)) {
                is AppResult.Success -> loadNotes(isRefresh = true)
                is AppResult.Error -> _events.send(NotesEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }

    fun onDeleteNote(note: StudyNote) {
        viewModelScope.launch {
            when (val res = noteRepository.deleteNote(note.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(notes = it.notes.filterNot { n -> n.id == note.id }) }
                    _events.send(NotesEvent.ShowMessage("Đã xóa ghi chú."))
                }
                is AppResult.Error -> _events.send(NotesEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }
}
