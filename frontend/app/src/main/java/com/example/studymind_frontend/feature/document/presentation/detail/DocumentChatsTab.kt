package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.chat.presentation.components.DeleteConversationDialog
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialog
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialogState
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.ui.components.ConversationCard
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.ShimmerListPlaceholder
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DocumentChatsUiState(
    val renameDialog: RenameConversationDialogState? = null,
    val deletingConversation: Conversation? = null,
    val isDeleting: Boolean = false
)

sealed interface DocumentChatsEvent {
    data class ShowMessage(val message: String) : DocumentChatsEvent
    data object Refresh : DocumentChatsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DocumentChatsViewModel @Inject constructor(
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val documentIdFlow = MutableStateFlow<String?>(null)

    private val _uiState = MutableStateFlow(DocumentChatsUiState())
    val uiState: StateFlow<DocumentChatsUiState> = _uiState.asStateFlow()

    private val _events = Channel<DocumentChatsEvent>(Channel.BUFFERED)
    val events: Flow<DocumentChatsEvent> = _events.receiveAsFlow()

    val pagedConversations: Flow<PagingData<Conversation>> = documentIdFlow
        .filterNotNull()
        .distinctUntilChanged()
        .flatMapLatest { docId ->
            chatRepository.observeConversationsPaged(
                keyword = null,
                documentId = docId,
                sort = ConversationSortOption.UPDATED_DESC
            )
        }
        .cachedIn(viewModelScope)

    fun bindDocumentId(documentId: String) {
        documentIdFlow.value = documentId
    }

    fun onOpenRename(conversation: Conversation) {
        _uiState.update {
            it.copy(renameDialog = RenameConversationDialogState(conversation.id, conversation.title))
        }
    }

    fun onDismissRename() {
        if (_uiState.value.renameDialog?.isSubmitting == true) return
        _uiState.update { it.copy(renameDialog = null) }
    }

    fun onRenameTitleChange(title: String) {
        _uiState.update { state ->
            state.copy(renameDialog = state.renameDialog?.copy(title = title, titleError = null, bannerError = null))
        }
    }

    fun onConfirmRename() {
        val dialog = _uiState.value.renameDialog ?: return
        if (dialog.isSubmitting) return
        val err = ChatValidation.validateTitle(dialog.title)
        if (err != null) {
            _uiState.update { it.copy(renameDialog = dialog.copy(titleError = err)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(renameDialog = dialog.copy(isSubmitting = true)) }
            when (val res = chatRepository.renameConversation(dialog.conversationId, dialog.title)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(renameDialog = null) }
                    _events.send(DocumentChatsEvent.Refresh)
                    _events.send(DocumentChatsEvent.ShowMessage("Đã đổi tên hội thoại."))
                }
                is AppResult.Error -> {
                    _uiState.update { state ->
                        state.copy(
                            renameDialog = state.renameDialog?.copy(
                                isSubmitting = false,
                                bannerError = UiErrorMapper.map(res.error).message
                            )
                        )
                    }
                }
            }
        }
    }

    fun onRequestDelete(conversation: Conversation) {
        _uiState.update { it.copy(deletingConversation = conversation) }
    }

    fun onDismissDelete() {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(deletingConversation = null) }
    }

    fun onConfirmDelete() {
        val target = _uiState.value.deletingConversation ?: return
        if (_uiState.value.isDeleting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val res = chatRepository.deleteConversation(target.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(deletingConversation = null, isDeleting = false) }
                    _events.send(DocumentChatsEvent.Refresh)
                    _events.send(DocumentChatsEvent.ShowMessage("Đã xóa hội thoại."))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(deletingConversation = null, isDeleting = false) }
                    _events.send(DocumentChatsEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }
}

/**
 * Tab 3 of S06: Real list of related RAG conversations (`GET /conversations?documentId={id}`)
 * with CTA to create a new conversation (BS05 preselected with this document).
 */
@Composable
fun DocumentChatsTab(
    documentId: String,
    documentStatus: DocumentStatus,
    refreshTrigger: Int,
    onOpenChatRoom: (conversationId: String) -> Unit,
    onStartNewConversation: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DocumentChatsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagedConversations.collectAsLazyPagingItems()
    val spacing = StudyMindThemeDefaults.spacing
    val isReady = documentStatus == DocumentStatus.READY

    LaunchedEffect(documentId) {
        viewModel.bindDocumentId(documentId)
    }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) pagingItems.refresh()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DocumentChatsEvent.ShowMessage -> onShowSnackbar(event.message)
                DocumentChatsEvent.Refresh -> pagingItems.refresh()
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (!isReady) {
            InlineNoticeBanner(
                message = "Tài liệu cần đạt trạng thái Sẵn sàng (READY) trước khi tạo hội thoại mới.",
                tone = NoticeTone.WARNING,
                modifier = Modifier.padding(horizontal = spacing.screenPadding, vertical = spacing.sm)
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val refreshState = pagingItems.loadState.refresh
            when {
                refreshState is LoadState.Loading && pagingItems.itemCount == 0 -> {
                    ShimmerListPlaceholder(itemCount = 3)
                }
                refreshState is LoadState.Error && pagingItems.itemCount == 0 -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được hội thoại liên quan",
                            description = refreshState.error.message ?: "Vui lòng thử lại.",
                            actionLabel = "Thử lại",
                            onActionClick = { pagingItems.retry() },
                            isError = true
                        )
                    }
                }
                refreshState is LoadState.NotLoading && pagingItems.itemCount == 0 -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.Forum,
                            title = "Chưa có hội thoại nào cho tài liệu này",
                            description = "Đặt câu hỏi trực tiếp cho AI dựa trên nội dung tài liệu kèm trích dẫn từng trang.",
                            actionLabel = if (isReady) "Bắt đầu hội thoại mới" else null,
                            onActionClick = if (isReady) onStartNewConversation else null
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = spacing.screenPadding,
                            vertical = spacing.md
                        ),
                        verticalArrangement = Arrangement.spacedBy(spacing.cardGap)
                    ) {
                        items(
                            count = pagingItems.itemCount,
                            key = pagingItems.itemKey { it.id }
                        ) { idx ->
                            val item = pagingItems[idx]
                            if (item != null) {
                                ConversationCard(
                                    conversation = item,
                                    onClick = { onOpenChatRoom(item.id) },
                                    onRenameClick = { viewModel.onOpenRename(item) },
                                    onDeleteClick = { viewModel.onRequestDelete(item) }
                                )
                            }
                        }

                        if (pagingItems.loadState.append is LoadState.Loading) {
                            item(key = "doc_chats_append") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.md),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = onStartNewConversation,
            enabled = isReady,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenPadding, vertical = spacing.md)
                .height(48.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text("Bắt đầu hội thoại mới", style = MaterialTheme.typography.labelLarge)
        }
    }

    uiState.renameDialog?.let { dialog ->
        RenameConversationDialog(
            state = dialog,
            onTitleChange = viewModel::onRenameTitleChange,
            onConfirm = viewModel::onConfirmRename,
            onDismiss = viewModel::onDismissRename
        )
    }

    uiState.deletingConversation?.let { conv ->
        DeleteConversationDialog(
            conversationTitle = conv.title,
            isDeleting = uiState.isDeleting,
            onConfirm = viewModel::onConfirmDelete,
            onDismiss = viewModel::onDismissDelete
        )
    }
}
