package com.example.studymind_frontend.feature.subject.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import com.example.studymind_frontend.feature.subject.domain.validation.SubjectValidation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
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
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SubjectsViewModel @Inject constructor(
    private val subjectRepository: SubjectRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SubjectsUiState())
    val uiState: StateFlow<SubjectsUiState> = _uiState.asStateFlow()

    private val _events = Channel<SubjectsEvent>(Channel.BUFFERED)
    val events: Flow<SubjectsEvent> = _events.receiveAsFlow()

    private val debouncedKeyword: Flow<String> = _uiState
        .map { it.searchQuery.trim() }
        .distinctUntilChanged()
        .debounce { query -> if (query.isEmpty()) 0L else AppConfig.SEARCH_DEBOUNCE_MS }

    private val sortFlow: Flow<SubjectSortOption> = _uiState
        .map { it.sortOption }
        .distinctUntilChanged()

    val pagedSubjects: Flow<PagingData<Subject>> = combine(debouncedKeyword, sortFlow) { keyword, sort ->
        keyword to sort
    }.flatMapLatest { (keyword, sort) ->
        subjectRepository.observeSubjectsPaged(
            keyword = keyword.ifEmpty { null },
            sort = sort
        )
    }.cachedIn(viewModelScope)

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onSortOptionSelected(option: SubjectSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    // DG03: Create / Edit Subject
    fun onOpenCreateDialog() {
        _uiState.update {
            it.copy(editorDialog = SubjectEditorDialogState())
        }
    }

    fun onOpenEditDialog(subject: Subject) {
        _uiState.update {
            it.copy(
                editorDialog = SubjectEditorDialogState(
                    editingSubjectId = subject.id,
                    name = subject.name,
                    description = subject.description.orEmpty(),
                    examDate = subject.examDate,
                    initialExamDate = subject.examDate,
                    targetWeeklyMinutes = subject.targetWeeklyMinutes
                )
            )
        }
    }

    fun onDismissEditorDialog() {
        if (_uiState.value.editorDialog?.isSubmitting == true) return
        _uiState.update { it.copy(editorDialog = null) }
    }

    fun onEditorNameChange(value: String) {
        _uiState.update { state ->
            state.copy(
                editorDialog = state.editorDialog?.copy(
                    name = value,
                    nameError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onEditorDescriptionChange(value: String) {
        _uiState.update { state ->
            state.copy(
                editorDialog = state.editorDialog?.copy(
                    description = value,
                    descriptionError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onEditorExamDateChange(isoDate: String?) {
        _uiState.update { state ->
            state.copy(
                editorDialog = state.editorDialog?.copy(
                    examDate = isoDate,
                    bannerError = null
                )
            )
        }
    }

    fun onEditorTargetWeeklyMinutesChange(minutes: Int) {
        _uiState.update { state ->
            state.copy(
                editorDialog = state.editorDialog?.copy(
                    targetWeeklyMinutes = minutes.coerceIn(15, 10080),
                    bannerError = null
                )
            )
        }
    }

    fun onSubmitEditorDialog() {
        val dialog = _uiState.value.editorDialog ?: return
        if (dialog.isSubmitting) return

        val nameError = SubjectValidation.validateName(dialog.name)
        val descError = SubjectValidation.validateDescription(dialog.description)

        if (nameError != null || descError != null) {
            _uiState.update { state ->
                state.copy(
                    editorDialog = dialog.copy(
                        nameError = nameError,
                        descriptionError = descError,
                        bannerError = null
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    editorDialog = dialog.copy(
                        isSubmitting = true,
                        nameError = null,
                        descriptionError = null,
                        bannerError = null
                    )
                )
            }

            val result = if (dialog.editingSubjectId == null) {
                subjectRepository.createSubject(
                    name = dialog.name,
                    description = dialog.description.trim().ifEmpty { null },
                    examDate = dialog.examDate,
                    targetWeeklyMinutes = dialog.targetWeeklyMinutes
                )
            } else {
                val shouldClearExamDate = dialog.initialExamDate != null && dialog.examDate == null
                subjectRepository.updateSubject(
                    id = dialog.editingSubjectId,
                    name = dialog.name,
                    // Empty string clears description to null on Backend PATCH
                    description = dialog.description.trim(),
                    examDate = dialog.examDate,
                    clearExamDate = shouldClearExamDate,
                    targetWeeklyMinutes = dialog.targetWeeklyMinutes
                )
            }

            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(editorDialog = null) }
                    _events.send(SubjectsEvent.RefreshList)
                    _events.send(SubjectsEvent.NotifySubjectsChanged)
                    val msg = if (dialog.isEditMode) {
                        "Đã cập nhật môn học \"${result.data.name}\""
                    } else {
                        "Đã tạo môn học \"${result.data.name}\""
                    }
                    _events.send(SubjectsEvent.ShowMessage(msg))
                }
                is AppResult.Error -> {
                    applyEditorError(result.error)
                }
            }
        }
    }

    // DG04: Delete Subject
    fun onRequestDeleteSubject(subject: Subject) {
        _uiState.update { it.copy(deletingSubject = subject) }
    }

    fun onDismissDeleteDialog() {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(deletingSubject = null) }
    }

    fun onConfirmDeleteSubject() {
        val target = _uiState.value.deletingSubject ?: return
        if (_uiState.value.isDeleting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val result = subjectRepository.deleteSubject(target.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(deletingSubject = null, isDeleting = false) }
                    _events.send(SubjectsEvent.RefreshList)
                    _events.send(SubjectsEvent.NotifySubjectsChanged)
                    _events.send(SubjectsEvent.ShowMessage("Đã xóa môn học \"${target.name}\""))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(deletingSubject = null, isDeleting = false) }
                    _events.send(SubjectsEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }

    private fun applyEditorError(error: AppError) {
        val uiError = UiErrorMapper.map(error)
        val apiError = error as? AppError.Api

        // 409 SUBJECT_409 attaches directly below name input per specification.
        if (apiError?.errorCode == ApiErrorCode.SUBJECT_ALREADY_EXISTS) {
            _uiState.update { state ->
                state.copy(
                    editorDialog = state.editorDialog?.copy(
                        isSubmitting = false,
                        nameError = uiError.message,
                        bannerError = null
                    )
                )
            }
            return
        }

        val hasFieldErrors = apiError?.errorCode == ApiErrorCode.VALIDATION_ERROR &&
            uiError.fieldErrors.isNotEmpty()
        val mappedNameError = if (hasFieldErrors && uiError.fieldErrors.containsKey("name")) {
            uiError.fieldErrors["name"]
        } else {
            null
        }
        val mappedDescError = if (hasFieldErrors && uiError.fieldErrors.containsKey("description")) {
            uiError.fieldErrors["description"]
        } else {
            null
        }

        _uiState.update { state ->
            state.copy(
                editorDialog = state.editorDialog?.copy(
                    isSubmitting = false,
                    nameError = mappedNameError,
                    descriptionError = mappedDescError,
                    bannerError = if (mappedNameError == null && mappedDescError == null) uiError.message else null
                )
            )
        }
    }
}
