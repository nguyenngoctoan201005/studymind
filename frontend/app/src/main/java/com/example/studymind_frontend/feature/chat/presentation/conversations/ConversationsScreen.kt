package com.example.studymind_frontend.feature.chat.presentation.conversations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.presentation.components.CreateConversationSheetHost
import com.example.studymind_frontend.feature.chat.presentation.components.CreateConversationViewModel
import com.example.studymind_frontend.feature.chat.presentation.components.DeleteConversationDialog
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialog
import com.example.studymind_frontend.ui.components.ConversationCard
import com.example.studymind_frontend.ui.components.ShimmerListPlaceholder
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindSearchBar
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.components.TopBarActionIconButton
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * S07: Conversations Screen (Bottom Navigation Tab 2).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    conversationsChangedFlag: Boolean,
    onConsumeChangedFlag: () -> Unit,
    onOpenChatRoom: (conversationId: String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: ConversationsViewModel = hiltViewModel(),
    createConversationViewModel: CreateConversationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagedConversations.collectAsLazyPagingItems()
    var showSortMenu by remember { mutableStateOf(false) }
    val spacing = StudyMindThemeDefaults.spacing

    LaunchedEffect(conversationsChangedFlag) {
        if (conversationsChangedFlag) {
            pagingItems.refresh()
            onConsumeChangedFlag()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ConversationsEvent.ShowMessage -> onShowSnackbar(event.message)
                ConversationsEvent.RefreshList -> pagingItems.refresh()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Hội thoại",
                actions = {
                    Box(modifier = Modifier.padding(end = 6.dp)) {
                        val isCustomSort = uiState.sortOption != ConversationSortOption.UPDATED_DESC
                        TopBarActionIconButton(
                            tooltip = "Sắp xếp hội thoại",
                            icon = Icons.Rounded.Tune,
                            active = isCustomSort,
                            showBadge = isCustomSort,
                            onClick = { showSortMenu = true }
                        )
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            ConversationSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = if (uiState.sortOption == option) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        viewModel.onSortOptionSelected(option)
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { createConversationViewModel.open(preselectedDocumentId = null) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.large,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Hội thoại mới", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            StudyMindSearchBar(
                query = uiState.searchQuery,
                onQueryChange = viewModel::onSearchQueryChange,
                placeholder = "Tìm cuộc hội thoại...",
                modifier = Modifier.padding(horizontal = spacing.screenPadding, vertical = spacing.md)
            )

            val isRefreshing = pagingItems.loadState.refresh is LoadState.Loading && pagingItems.itemCount > 0

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { pagingItems.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                ConversationsListBody(
                    pagingItems = pagingItems,
                    hasSearchQuery = uiState.searchQuery.isNotBlank(),
                    onConversationClick = { onOpenChatRoom(it.id) },
                    onRenameClick = viewModel::onOpenRenameDialog,
                    onDeleteClick = viewModel::onRequestDelete,
                    onCreateClick = { createConversationViewModel.open(preselectedDocumentId = null) },
                    onClearSearch = { viewModel.onSearchQueryChange("") }
                )
            }
        }
    }

    // BS05: Create Conversation Sheet
    CreateConversationSheetHost(
        viewModel = createConversationViewModel,
        onConversationCreated = { newId ->
            pagingItems.refresh()
            onOpenChatRoom(newId)
        }
    )

    // DG06: Rename Conversation Dialog
    uiState.renameDialog?.let { dialogState ->
        RenameConversationDialog(
            state = dialogState,
            onTitleChange = viewModel::onRenameTitleChange,
            onConfirm = viewModel::onConfirmRename,
            onDismiss = viewModel::onDismissRenameDialog
        )
    }

    // DG07: Delete Conversation Dialog
    uiState.deletingConversation?.let { conversation ->
        DeleteConversationDialog(
            conversationTitle = conversation.title,
            isDeleting = uiState.isDeleting,
            onConfirm = viewModel::onConfirmDelete,
            onDismiss = viewModel::onDismissDeleteDialog
        )
    }
}

@Composable
private fun ConversationsListBody(
    pagingItems: LazyPagingItems<Conversation>,
    hasSearchQuery: Boolean,
    onConversationClick: (Conversation) -> Unit,
    onRenameClick: (Conversation) -> Unit,
    onDeleteClick: (Conversation) -> Unit,
    onCreateClick: () -> Unit,
    onClearSearch: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    val refreshState = pagingItems.loadState.refresh

    when {
        refreshState is LoadState.Loading && pagingItems.itemCount == 0 -> {
            ShimmerListPlaceholder(itemCount = 5)
        }
        refreshState is LoadState.Error && pagingItems.itemCount == 0 -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StateFeedbackView(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Không tải được danh sách hội thoại",
                    description = refreshState.error.message ?: "Vui lòng kiểm tra kết nối mạng và thử lại.",
                    actionLabel = "Thử lại",
                    onActionClick = { pagingItems.retry() },
                    isError = true
                )
            }
        }
        refreshState is LoadState.NotLoading && pagingItems.itemCount == 0 -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (hasSearchQuery) {
                    StateFeedbackView(
                        icon = Icons.Rounded.SearchOff,
                        title = "Không tìm thấy hội thoại khớp",
                        description = "Thử nhập từ khóa khác hoặc xóa bộ lọc tìm kiếm.",
                        actionLabel = "Xóa từ khóa",
                        onActionClick = onClearSearch
                    )
                } else {
                    StateFeedbackView(
                        icon = Icons.Rounded.Forum,
                        title = "Bắt đầu hỏi đáp với tài liệu của bạn",
                        description = "Chọn từ 1 đến 10 tài liệu PDF đã sẵn sàng để đặt câu hỏi và đối chiếu trích dẫn trang.",
                        actionLabel = "Tạo hội thoại mới",
                        onActionClick = onCreateClick
                    )
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = spacing.xs,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.cardGap)
            ) {
                items(
                    count = pagingItems.itemCount,
                    key = pagingItems.itemKey { it.id }
                ) { index ->
                    val item = pagingItems[index]
                    if (item != null) {
                        ConversationCard(
                            conversation = item,
                            onClick = { onConversationClick(item) },
                            onRenameClick = { onRenameClick(item) },
                            onDeleteClick = { onDeleteClick(item) }
                        )
                    }
                }

                when (val appendState = pagingItems.loadState.append) {
                    is LoadState.Loading -> {
                        item(key = "chat_append_loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.lg),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                    is LoadState.Error -> {
                        item(key = "chat_append_error") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.md),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = appendState.error.message ?: "Không tải thêm được hội thoại",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                TextButton(onClick = { pagingItems.retry() }) {
                                    Text("Thử lại")
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}
