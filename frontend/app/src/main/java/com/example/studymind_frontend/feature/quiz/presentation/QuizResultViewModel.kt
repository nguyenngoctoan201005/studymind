package com.example.studymind_frontend.feature.quiz.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.quiz.domain.model.QuizAttemptResult
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QuizResultUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val result: QuizAttemptResult? = null
)

@HiltViewModel
class QuizResultViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val quizRepository: QuizRepository
) : ViewModel() {

    private val attemptId: String = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.QuizResult>().attemptId
    }.getOrElse {
        savedStateHandle.get<String>("attemptId").orEmpty()
    }

    private val _uiState = MutableStateFlow(QuizResultUiState())
    val uiState: StateFlow<QuizResultUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = quizRepository.getAttemptResult(attemptId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, result = res.data) }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = UiErrorMapper.map(res.error).message)
                }
            }
        }
    }
}
