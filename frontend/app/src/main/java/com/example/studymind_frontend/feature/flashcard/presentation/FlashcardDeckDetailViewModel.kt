package com.example.studymind_frontend.feature.flashcard.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckDetail
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.ui.navigation.StudyMindRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FlashcardDeckDetailUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val deck: FlashcardDeckDetail? = null,
    val isSubmittingCard: Boolean = false
)

sealed interface FlashcardDeckDetailEvent {
    data class ShowMessage(val message: String) : FlashcardDeckDetailEvent
}

@HiltViewModel
class FlashcardDeckDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val flashcardRepository: FlashcardRepository
) : ViewModel() {

    private val deckId: String = runCatching {
        savedStateHandle.toRoute<StudyMindRoute.FlashcardDeckDetail>().deckId
    }.getOrElse {
        savedStateHandle.get<String>("deckId").orEmpty()
    }

    private val _uiState = MutableStateFlow(FlashcardDeckDetailUiState())
    val uiState: StateFlow<FlashcardDeckDetailUiState> = _uiState.asStateFlow()

    private val _events = Channel<FlashcardDeckDetailEvent>(Channel.BUFFERED)
    val events: Flow<FlashcardDeckDetailEvent> = _events.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = flashcardRepository.getDeckDetail(deckId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, deck = res.data) }
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = UiErrorMapper.map(res.error).message)
                }
            }
        }
    }

    fun onUpdateDeck(title: String, description: String?) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty() || _uiState.value.isSubmittingCard) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingCard = true) }
            when (val res = flashcardRepository.updateDeck(deckId, trimmedTitle, description?.trim() ?: "")) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmittingCard = false, deck = res.data) }
                    _events.send(FlashcardDeckDetailEvent.ShowMessage("Đã cập nhật bộ thẻ."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmittingCard = false) }
                    _events.send(FlashcardDeckDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onAddCard(front: String, back: String, hint: String?) {
        if (front.isBlank() || back.isBlank() || _uiState.value.isSubmittingCard) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingCard = true) }
            when (val res = flashcardRepository.addCard(deckId, front, back, hint)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmittingCard = false) }
                    _events.send(FlashcardDeckDetailEvent.ShowMessage("Đã thêm thẻ mới."))
                    load()
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmittingCard = false) }
                    _events.send(FlashcardDeckDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onUpdateCard(cardId: String, front: String, back: String, hint: String?) {
        if (front.isBlank() || back.isBlank() || _uiState.value.isSubmittingCard) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingCard = true) }
            when (val res = flashcardRepository.updateCard(cardId, front, back, hint)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmittingCard = false) }
                    _events.send(FlashcardDeckDetailEvent.ShowMessage("Đã cập nhật thẻ ghi nhớ."))
                    load()
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isSubmittingCard = false) }
                    _events.send(FlashcardDeckDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onDeleteCard(cardId: String) {
        viewModelScope.launch {
            when (val res = flashcardRepository.deleteCard(cardId)) {
                is AppResult.Success -> {
                    _events.send(FlashcardDeckDetailEvent.ShowMessage("Đã xóa thẻ."))
                    load()
                }
                is AppResult.Error -> {
                    _events.send(FlashcardDeckDetailEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }
}
