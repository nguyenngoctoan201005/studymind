package com.example.studymind_frontend.feature.quiz.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.quiz.domain.model.QuizDetail
import com.example.studymind_frontend.feature.quiz.domain.model.QuizQuestionCheckFeedback
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QuizPlayerUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val quiz: QuizDetail? = null,
    val attemptId: String? = null,
    val currentIndex: Int = 0,
    val selectedAnswers: Map<String, Int> = emptyMap(),
    val instantCheckEnabled: Boolean = false,
    val checkedFeedbackByQuestionId: Map<String, QuizQuestionCheckFeedback> = emptyMap(),
    val checkingQuestionId: String? = null,
    val isSubmitting: Boolean = false,
    val startedAtMs: Long = System.currentTimeMillis()
) {
    val currentQuestion get() = quiz?.questions?.getOrNull(currentIndex)
    val currentFeedback get() = currentQuestion?.let { checkedFeedbackByQuestionId[it.id] }
    val totalQuestions get() = quiz?.questions?.size ?: 0
    val answeredCount get() = selectedAnswers.size
    val isLastQuestion get() = totalQuestions > 0 && currentIndex == totalQuestions - 1
}

sealed interface QuizPlayerEvent {
    data class NavigateToResult(val attemptId: String) : QuizPlayerEvent
    data class ShowMessage(val message: String) : QuizPlayerEvent
}

@HiltViewModel
class QuizPlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val quizRepository: QuizRepository
) : ViewModel() {

    private val quizId: String = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.QuizPlayer>().quizId
    }.getOrElse {
        savedStateHandle.get<String>("quizId").orEmpty()
    }

    private val _uiState = MutableStateFlow(QuizPlayerUiState())
    val uiState: StateFlow<QuizPlayerUiState> = _uiState.asStateFlow()

    private val _events = Channel<QuizPlayerEvent>(Channel.BUFFERED)
    val events: Flow<QuizPlayerEvent> = _events.receiveAsFlow()

    init {
        loadAndStart()
    }

    fun loadAndStart() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val detailResult = quizRepository.getQuizDetail(quizId)
            if (detailResult is AppResult.Error) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = UiErrorMapper.map(detailResult.error).message)
                }
                return@launch
            }
            val quiz = (detailResult as AppResult.Success).data
            val attemptResult = quizRepository.startAttempt(quizId)
            if (attemptResult is AppResult.Error) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = UiErrorMapper.map(attemptResult.error).message)
                }
                return@launch
            }
            val attempt = (attemptResult as AppResult.Success).data
            _uiState.update {
                QuizPlayerUiState(
                    isLoading = false,
                    quiz = quiz,
                    attemptId = attempt.id,
                    startedAtMs = System.currentTimeMillis()
                )
            }
        }
    }

    fun onToggleInstantCheck() {
        _uiState.update { it.copy(instantCheckEnabled = !it.instantCheckEnabled) }
    }

    fun onSelectOption(questionId: String, optionIndex: Int) {
        val state = _uiState.value
        if (state.isSubmitting || state.checkingQuestionId != null) return
        // Once checked in instant-check mode, lock the answer for this question
        if (state.checkedFeedbackByQuestionId.containsKey(questionId)) return
        _uiState.update { cur ->
            cur.copy(selectedAnswers = cur.selectedAnswers + (questionId to optionIndex))
        }
    }

    fun onCheckCurrentAnswer() {
        val state = _uiState.value
        val question = state.currentQuestion ?: return
        val selected = state.selectedAnswers[question.id] ?: return
        if (state.checkingQuestionId != null || state.checkedFeedbackByQuestionId.containsKey(question.id)) return

        viewModelScope.launch {
            _uiState.update { it.copy(checkingQuestionId = question.id) }
            when (val res = quizRepository.checkQuestionAnswer(quizId, question.id, selected)) {
                is AppResult.Success -> {
                    _uiState.update { cur ->
                        cur.copy(
                            checkingQuestionId = null,
                            checkedFeedbackByQuestionId = cur.checkedFeedbackByQuestionId + (question.id to res.data)
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(checkingQuestionId = null) }
                    _events.send(QuizPlayerEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onPrevious() {
        _uiState.update { state ->
            state.copy(currentIndex = (state.currentIndex - 1).coerceAtLeast(0))
        }
    }

    fun onNext() {
        _uiState.update { state ->
            val maxIndex = (state.totalQuestions - 1).coerceAtLeast(0)
            state.copy(currentIndex = (state.currentIndex + 1).coerceAtMost(maxIndex))
        }
    }

    fun onJumpTo(index: Int) {
        _uiState.update { state ->
            val maxIndex = (state.totalQuestions - 1).coerceAtLeast(0)
            state.copy(currentIndex = index.coerceIn(0, maxIndex))
        }
    }

    fun onSubmit() {
        val state = _uiState.value
        val attemptId = state.attemptId ?: return
        val quiz = state.quiz ?: return
        if (state.isSubmitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val elapsedSec = ((System.currentTimeMillis() - state.startedAtMs) / 1000L).toInt().coerceAtLeast(1)
            val fullAnswers: Map<String, Int?> = quiz.questions.associate { q ->
                q.id to state.selectedAnswers[q.id]
            }
            when (val res = quizRepository.submitAttempt(attemptId, fullAnswers, elapsedSec)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(QuizPlayerEvent.NavigateToResult(res.data.id))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _events.send(QuizPlayerEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }
}
