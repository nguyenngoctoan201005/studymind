package com.example.studymind_frontend.feature.practice.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.quiz.domain.model.QuizDifficulty
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DocumentStudyActionsUiState(
    val showGenerateQuizSheet: Boolean = false,
    val isGeneratingQuiz: Boolean = false,
    val quizError: String? = null,
    val showGenerateFlashcardsSheet: Boolean = false,
    val isGeneratingFlashcards: Boolean = false,
    val flashcardsError: String? = null
)

sealed interface DocumentStudyActionEvent {
    data class QuizCreated(val quizId: String) : DocumentStudyActionEvent
    data class DeckCreated(val deckId: String) : DocumentStudyActionEvent
    data class ShowMessage(val message: String) : DocumentStudyActionEvent
}

@HiltViewModel
class DocumentStudyActionsViewModel @Inject constructor(
    private val quizRepository: QuizRepository,
    private val flashcardRepository: FlashcardRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DocumentStudyActionsUiState())
    val uiState: StateFlow<DocumentStudyActionsUiState> = _uiState.asStateFlow()

    private val _events = Channel<DocumentStudyActionEvent>(Channel.BUFFERED)
    val events: Flow<DocumentStudyActionEvent> = _events.receiveAsFlow()

    fun openQuizSheet() {
        _uiState.update { it.copy(showGenerateQuizSheet = true, quizError = null) }
    }

    fun dismissQuizSheet() {
        if (_uiState.value.isGeneratingQuiz) return
        _uiState.update { it.copy(showGenerateQuizSheet = false, quizError = null) }
    }

    fun generateQuiz(
        documentId: String? = null,
        subjectId: String? = null,
        questionCount: Int,
        difficulty: QuizDifficulty,
        pageFrom: Int? = null,
        pageTo: Int? = null
    ) {
        if (_uiState.value.isGeneratingQuiz) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingQuiz = true, quizError = null) }
            when (
                val res = quizRepository.generateQuiz(
                    documentId = documentId,
                    subjectId = subjectId,
                    questionCount = questionCount,
                    difficulty = difficulty,
                    pageFrom = pageFrom,
                    pageTo = pageTo
                )
            ) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isGeneratingQuiz = false, showGenerateQuizSheet = false) }
                    _events.send(DocumentStudyActionEvent.ShowMessage("Đã tạo bài Quiz (${res.data.questionCount} câu)."))
                    _events.send(DocumentStudyActionEvent.QuizCreated(res.data.id))
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isGeneratingQuiz = false, quizError = UiErrorMapper.map(res.error).message)
                    }
                }
            }
        }
    }

    fun openFlashcardsSheet() {
        _uiState.update { it.copy(showGenerateFlashcardsSheet = true, flashcardsError = null) }
    }

    fun dismissFlashcardsSheet() {
        if (_uiState.value.isGeneratingFlashcards) return
        _uiState.update { it.copy(showGenerateFlashcardsSheet = false, flashcardsError = null) }
    }

    fun generateFlashcards(
        documentId: String? = null,
        subjectId: String? = null,
        cardCount: Int,
        pageFrom: Int? = null,
        pageTo: Int? = null
    ) {
        if (_uiState.value.isGeneratingFlashcards) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingFlashcards = true, flashcardsError = null) }
            when (
                val res = flashcardRepository.generateDeck(
                    documentId = documentId,
                    subjectId = subjectId,
                    cardCount = cardCount,
                    pageFrom = pageFrom,
                    pageTo = pageTo
                )
            ) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isGeneratingFlashcards = false, showGenerateFlashcardsSheet = false) }
                    _events.send(DocumentStudyActionEvent.ShowMessage("Đã tạo bộ thẻ \"${res.data.title}\" (${res.data.totalCards} thẻ)."))
                    _events.send(DocumentStudyActionEvent.DeckCreated(res.data.id))
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isGeneratingFlashcards = false, flashcardsError = UiErrorMapper.map(res.error).message)
                    }
                }
            }
        }
    }
}
