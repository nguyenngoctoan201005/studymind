package com.example.studymind_frontend.feature.chat.presentation.conversations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialogState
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

data class ConversationsUiState(
    val searchQuery: String = "",
    val sortOption: ConversationSortOption = ConversationSortOption.UPDATED_DESC,
    val renameDialog: RenameConversationDialogState? = null,
    val deletingConversation: Conversation? = null,
    val isDeleting: Boolean = false
)

sealed interface ConversationsEvent {
    data class ShowMessage(val message: String) : ConversationsEvent
    data object RefreshList : ConversationsEvent
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class ConversationsViewModel @Inject constructor(
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConversationsUiState())
    val uiState: StateFlow<ConversationsUiState> = _uiState.asStateFlow()

    private val _events = Channel<ConversationsEvent>(Channel.BUFFERED)
    val events: Flow<ConversationsEvent> = _events.receiveAsFlow()

    private val debouncedKeyword = _uiState
        .map { it.searchQuery.trim() }
        .distinctUntilChanged()
        .debounce { query -> if (query.isEmpty()) 0L else AppConfig.SEARCH_DEBOUNCE_MS }

    private val sortFlow = _uiState
        .map { it.sortOption }
        .distinctUntilChanged()

    val pagedConversations: Flow<PagingData<Conversation>> = combine(
        debouncedKeyword,
        sortFlow
    ) { keyword, sort -> keyword to sort }
        .flatMapLatest { (keyword, sort) ->
            chatRepository.observeConversationsPaged(
                keyword = keyword.ifEmpty { null },
                documentId = null,
                sort = sort
            )
        }
        .cachedIn(viewModelScope)

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onSortOptionSelected(option: ConversationSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    // DG06: Rename Conversation
    fun onOpenRenameDialog(conversation: Conversation) {
        _uiState.update {
            it.copy(
                renameDialog = RenameConversationDialogState(
                    conversationId = conversation.id,
                    title = conversation.title
                )
            )
        }
    }

    fun onDismissRenameDialog() {
        if (_uiState.value.renameDialog?.isSubmitting == true) return
        _uiState.update { it.copy(renameDialog = null) }
    }

    fun onRenameTitleChange(title: String) {
        _uiState.update { state ->
            state.copy(
                renameDialog = state.renameDialog?.copy(
                    title = title,
                    titleError = null,
                    bannerError = null
                )
            )
        }
    }

    fun onConfirmRename() {
        val dialog = _uiState.value.renameDialog ?: return
        if (dialog.isSubmitting) return
        val error = ChatValidation.validateTitle(dialog.title)
        if (error != null) {
            _uiState.update { it.copy(renameDialog = dialog.copy(titleError = error)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(renameDialog = dialog.copy(isSubmitting = true)) }
            when (val result = chatRepository.renameConversation(dialog.conversationId, dialog.title)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(renameDialog = null) }
                    _events.send(ConversationsEvent.RefreshList)
                    _events.send(ConversationsEvent.ShowMessage("Đã đổi tên hội thoại."))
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

    // DG07: Delete Conversation
    fun onRequestDelete(conversation: Conversation) {
        _uiState.update { it.copy(deletingConversation = conversation) }
    }

    fun onDismissDeleteDialog() {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(deletingConversation = null) }
    }

    fun onConfirmDelete() {
        val target = _uiState.value.deletingConversation ?: return
        if (_uiState.value.isDeleting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val result = chatRepository.deleteConversation(target.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(deletingConversation = null, isDeleting = false) }
                    _events.send(ConversationsEvent.RefreshList)
                    _events.send(ConversationsEvent.ShowMessage("Đã xóa hội thoại \"${target.title}\""))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(deletingConversation = null, isDeleting = false) }
                    _events.send(ConversationsEvent.ShowMessage(UiErrorMapper.map(result.error).message))
                }
            }
        }
    }
}
