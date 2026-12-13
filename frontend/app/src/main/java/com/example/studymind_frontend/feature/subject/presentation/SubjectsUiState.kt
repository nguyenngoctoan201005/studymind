package com.example.studymind_frontend.feature.subject.presentation

import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption

data class SubjectEditorDialogState(
    val editingSubjectId: String? = null,
    val name: String = "",
    val description: String = "",
    val examDate: String? = null,
    val initialExamDate: String? = null,
    val targetWeeklyMinutes: Int = 180,
    val nameError: String? = null,
    val descriptionError: String? = null,
    val bannerError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditMode: Boolean get() = editingSubjectId != null
}

data class SubjectsUiState(
    val searchQuery: String = "",
    val sortOption: SubjectSortOption = SubjectSortOption.NAME_ASC,
    val editorDialog: SubjectEditorDialogState? = null,
    val deletingSubject: Subject? = null,
    val isDeleting: Boolean = false
)

sealed interface SubjectsEvent {
    data class ShowMessage(val message: String) : SubjectsEvent
    data object RefreshList : SubjectsEvent
    data object NotifySubjectsChanged : SubjectsEvent
}
