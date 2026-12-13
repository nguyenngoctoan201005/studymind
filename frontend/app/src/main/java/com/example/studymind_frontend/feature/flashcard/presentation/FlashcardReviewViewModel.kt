package com.example.studymind_frontend.feature.flashcard.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardItem
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardReviewRating
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FlashcardReviewUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val queue: List<FlashcardItem> = emptyList(),
    val currentIndex: Int = 0,
    val isFlipped: Boolean = false,
    val showHint: Boolean = false,
    val isSubmittingRating: Boolean = false,
    val reviewedCount: Int = 0
) {
    val currentCard: FlashcardItem? get() = queue.getOrNull(currentIndex)
    val isCompleted: Boolean get() = !isLoading && errorMessage == null && currentIndex >= queue.size
}

sealed interface FlashcardReviewEvent {
    data class ShowMessage(val message: String) : FlashcardReviewEvent
}

@HiltViewModel
class FlashcardReviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val flashcardRepository: FlashcardRepository
) : ViewModel() {

    private val route = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.FlashcardReview>()
    }.getOrElse {
        StudyMindRoute.FlashcardReview()
    }

    private val _uiState = MutableStateFlow(FlashcardReviewUiState())
    val uiState: StateFlow<FlashcardReviewUiState> = _uiState.asStateFlow()

    private val _events = Channel<FlashcardReviewEvent>(Channel.BUFFERED)
    val events: Flow<FlashcardReviewEvent> = _events.receiveAsFlow()

    init {
        loadDueQueue()
    }

    fun loadDueQueue() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (
                val res = flashcardRepository.getDueCards(
                    deckId = route.deckId,
                    subjectId = route.subjectId,
                    documentId = route.documentId
                )
            ) {
                is AppResult.Success -> _uiState.update {
                    FlashcardReviewUiState(
                        isLoading = false,
                        queue = res.data.cards,
                        currentIndex = 0
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = UiErrorMapper.map(res.error).message)
                }
            }
        }
    }

    fun onToggleFlip() {
        if (_uiState.value.isSubmittingRating) return
        _uiState.update { it.copy(isFlipped = !it.isFlipped) }
    }

    fun onRevealHint() {
        _uiState.update { it.copy(showHint = true) }
    }

    fun onSubmitRating(rating: FlashcardReviewRating) {
        val state = _uiState.value
        val card = state.currentCard ?: return
        if (state.isSubmittingRating) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingRating = true) }
            when (val res = flashcardRepository.reviewCard(card.id, rating)) {
                is AppResult.Success -> {
                    _uiState.update { cur ->
                        cur.copy(
                            isSubmittingRating = false,
                            currentIndex = cur.currentIndex + 1,
                            isFlipped = false,
                            showHint = false,
                            reviewedCount = cur.reviewedCount + 1
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmittingRating = false) }
                    _events.send(FlashcardReviewEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }
}
