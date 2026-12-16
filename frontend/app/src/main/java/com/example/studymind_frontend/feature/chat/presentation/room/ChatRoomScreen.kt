package com.example.studymind_frontend.feature.chat.presentation.room

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.chat.presentation.components.CitationPreviewBottomSheet
import com.example.studymind_frontend.feature.chat.presentation.components.DeleteConversationDialog
import com.example.studymind_frontend.feature.chat.presentation.components.MultiDocumentPickerBottomSheet
import com.example.studymind_frontend.feature.chat.presentation.components.RenameConversationDialog
import com.example.studymind_frontend.feature.chat.presentation.components.StudyModePickerBottomSheet
import com.example.studymind_frontend.ui.components.AsyncThinkingBubble
import com.example.studymind_frontend.ui.components.ChatMessageBubble
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.MarkdownReader
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * S08: RAG Chat Room Screen (No Bottom Navigation Bar, full IME handling).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatRoomScreen(
    onNavigateBack: () -> Unit,
    onConversationsChanged: () -> Unit,
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int) -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: ChatRoomViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showOverflowMenu by remember { mutableStateOf(false) }
    val spacing = StudyMindThemeDefaults.spacing

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ChatRoomEvent.ShowMessage -> onShowSnackbar(event.message)
                ChatRoomEvent.NotifyConversationsChanged -> onConversationsChanged()
                ChatRoomEvent.NavigateBackAfterDelete -> onNavigateBack()
            }
        }
    }

    // Load older pages smoothly as user scrolls toward the oldest visible item
    val shouldLoadOlder by remember(uiState.messages.size, uiState.hasMoreOlderMessages) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            uiState.hasMoreOlderMessages && uiState.messages.isNotEmpty() && lastVisible >= uiState.messages.size - 3
        }
    }
    LaunchedEffect(shouldLoadOlder) {
        if (shouldLoadOlder) {
            viewModel.loadOlderMessages()
        }
    }

    // Auto-scroll to bottom (index 0 in reverseLayout) when sending a new message
    LaunchedEffect(uiState.isSending, uiState.messages.firstOrNull()?.id) {
        if (uiState.isSending && uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    val conversation = uiState.conversation

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            StudyMindTopBar(
                title = conversation?.title ?: "Phòng Chat RAG",
                onTitleClick = if (conversation != null) viewModel::onOpenRenameDialog else null,
                onNavigateBack = onNavigateBack,
                showDivider = false,
                actions = {
                    if (conversation != null) {
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Tác vụ hội thoại"
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Đổi tên hội thoại") },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onOpenRenameDialog()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Quản lý tài liệu nguồn") },
                                    leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                    enabled = !uiState.isGenerating,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onOpenManageScopeSheet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Đổi chế độ học (${conversation.studyMode.label})") },
                                    leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null) },
                                    enabled = !uiState.isGenerating,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onOpenStudyModeSheet()
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (uiState.isGenerating) "Đang trả lời (tạm khóa xóa)" else "Xóa hội thoại",
                                            color = if (uiState.isGenerating) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = if (uiState.isGenerating) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    },
                                    enabled = !uiState.isGenerating,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onRequestDeleteConversation()
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isInitialLoading -> {
                    LoadingStateView(message = "Đang tải cuộc hội thoại...")
                }

                uiState.initialError != null && conversation == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được hội thoại",
                            description = uiState.initialError.orEmpty(),
                            actionLabel = "Thử lại",
                            onActionClick = viewModel::loadInitial,
                            isError = true
                        )
                    }
                }

                conversation != null -> {
                    // Sticky Context Bar (Document scope + StudyMode switcher)
                    ChatContextBar(
                        conversation = conversation,
                        enabled = !uiState.isGenerating,
                        onDocumentsClick = viewModel::onOpenManageScopeSheet,
                        onStudyModeClick = viewModel::onOpenStudyModeSheet
                    )

                    if (!uiState.inlineBannerError.isNullOrBlank()) {
                        InlineNoticeBanner(
                            message = uiState.inlineBannerError.orEmpty(),
                            tone = if (uiState.isIndeterminateTimeoutBanner) NoticeTone.WARNING else NoticeTone.ERROR,
                            actionLabel = "Đóng",
                            onActionClick = viewModel::onDismissInlineError,
                            modifier = Modifier.padding(
                                horizontal = spacing.screenPadding,
                                vertical = spacing.xs
                            )
                        )
                    }

                    // Messages Area
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (uiState.messages.isEmpty() && !uiState.isSending) {
                            EmptyChatPromptSection(
                                prompts = uiState.contextualPromptChips,
                                enabled = uiState.hasReadyDocument && !uiState.isGenerating,
                                documentCount = conversation.readyDocuments.size,
                                onPromptClick = viewModel::onPromptChipClick
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                reverseLayout = true,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    horizontal = spacing.screenPadding,
                                    vertical = spacing.md
                                ),
                                verticalArrangement = Arrangement.spacedBy(spacing.md)
                            ) {
                                // Index 0 (bottom) when waiting or streaming AI response
                                if (uiState.isSending) {
                                    item(key = "thinking_bubble") {
                                        if (uiState.streamingText.isNotEmpty() || uiState.streamingSources.isNotEmpty()) {
                                            StreamingAssistantBubble(
                                                text = uiState.streamingText,
                                                statusMessage = uiState.streamingStatusMessage,
                                                sources = uiState.streamingSources
                                            )
                                        } else {
                                            AsyncThinkingBubble(
                                                statusText = uiState.streamingStatusMessage
                                                    ?: "Đang tìm kiếm trong tài liệu và tổng hợp câu trả lời..."
                                            )
                                        }
                                    }
                                }

                                items(
                                    items = uiState.messages,
                                    key = { it.id }
                                ) { msg ->
                                    ChatMessageBubble(
                                        message = msg,
                                        canRegenerate = msg.id == uiState.regenerableAssistantMessageId,
                                        isRegeneratingThisMessage = msg.id == uiState.regeneratingMessageId,
                                        onSourceClick = { source -> viewModel.onSourceClick(msg.id, source) },
                                        onRegenerateClick = { viewModel.onRegenerateMessage(msg) },
                                        onCopiedFeedback = onShowSnackbar,
                                        onCreateFlashcardClick = if (msg.canCreateFlashcard) {
                                            { viewModel.onCreateFlashcardFromMessage(msg) }
                                        } else {
                                            null
                                        },
                                        isCreatingFlashcard = uiState.creatingFlashcardMessageId == msg.id,
                                        onSaveNoteClick = if (msg.canSaveAsNote) {
                                            { viewModel.onSaveNoteFromMessage(msg) }
                                        } else {
                                            null
                                        },
                                        isSavingNote = uiState.savingNoteMessageId == msg.id
                                    )
                                }

                                if (uiState.isLoadingOlderMessages) {
                                    item(key = "loading_older_messages") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(spacing.sm),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Composer Area or Unavailable-Documents Guard Banner
                    ChatComposerArea(
                        hasReadyDocument = uiState.hasReadyDocument,
                        text = uiState.composerText,
                        isGenerating = uiState.isGenerating,
                        isSending = uiState.isSending,
                        onTextChange = viewModel::onComposerTextChange,
                        onSendClick = viewModel::onSendMessage,
                        onCancelStreaming = viewModel::onCancelStreaming,
                        onSelectDocumentsClick = viewModel::onOpenManageScopeSheet
                    )
                }
            }
        }
    }

    // BS06: Manage Conversation Document Scope Sheet
    uiState.manageScopeSheet?.let { sheet ->
        MultiDocumentPickerBottomSheet(
            sheetTitle = "Quản lý tài liệu nguồn",
            confirmLabel = "Lưu thay đổi",
            documents = sheet.documents,
            subjects = sheet.subjects,
            selectedDocumentIds = sheet.selectedDocumentIds,
            searchQuery = sheet.searchQuery,
            subjectFilter = sheet.subjectFilter,
            isLoadingDocuments = sheet.isLoading,
            loadError = sheet.loadError,
            isSubmitting = sheet.isSaving,
            submitError = sheet.saveError,
            showTitleInput = false,
            onSearchQueryChange = viewModel::onScopeSearchQueryChange,
            onSubjectFilterChange = viewModel::onScopeSubjectFilterChange,
            onToggleDocument = viewModel::onToggleScopeDocument,
            onRetryLoad = viewModel::loadScopePickerData,
            onConfirm = viewModel::onConfirmSaveScope,
            onDismiss = viewModel::onDismissManageScopeSheet
        )
    }

    // StudyMode Switcher Sheet
    if (uiState.showStudyModeSheet && conversation != null) {
        StudyModePickerBottomSheet(
            currentMode = conversation.studyMode,
            isUpdating = uiState.isUpdatingStudyMode,
            onSelectMode = viewModel::onSelectStudyMode,
            onDismiss = viewModel::onDismissStudyModeSheet
        )
    }

    // BS07: Citation Preview Sheet
    uiState.previewingSource?.let { source ->
        CitationPreviewBottomSheet(
            source = source,
            onOpenAtPage = { docId, pageNumber ->
                viewModel.onDismissCitationSheet()
                onOpenDocumentAtPage(docId, pageNumber)
            },
            onDismiss = viewModel::onDismissCitationSheet
        )
    }

    // DG06: Rename Conversation Dialog
    uiState.renameDialog?.let { dialog ->
        RenameConversationDialog(
            state = dialog,
            onTitleChange = viewModel::onRenameTitleChange,
            onConfirm = viewModel::onConfirmRename,
            onDismiss = viewModel::onDismissRenameDialog
        )
    }

    // DG07: Delete Conversation Dialog
    if (uiState.showDeleteDialog && conversation != null) {
        DeleteConversationDialog(
            conversationTitle = conversation.title,
            isDeleting = uiState.isDeleting,
            onConfirm = viewModel::onConfirmDeleteConversation,
            onDismiss = viewModel::onDismissDeleteDialog
        )
    }
}

@Composable
private fun ChatContextBar(
    conversation: Conversation,
    enabled: Boolean,
    onDocumentsClick: () -> Unit,
    onStudyModeClick: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    val semantic = StudyMindThemeDefaults.semanticColors
    val readyDocs = conversation.readyDocuments

    val label = when {
        readyDocs.isEmpty() -> "Chọn tài liệu"
        readyDocs.size == 1 -> readyDocs.first().title
        else -> "${readyDocs.size} tài liệu"
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.6f)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenPadding, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onDocumentsClick,
                    enabled = enabled,
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (readyDocs.size > 1) Icons.AutoMirrored.Rounded.LibraryBooks else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = if (readyDocs.isEmpty()) semantic.processing else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (conversation.hasUnavailableDocuments) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(semantic.processing)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Quản lý tài liệu",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Surface(
                    onClick = onStudyModeClick,
                    enabled = enabled,
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = "Chế độ học",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = conversation.studyMode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatPromptSection(
    prompts: List<String>,
    enabled: Boolean,
    documentCount: Int,
    onPromptClick: (String) -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl, vertical = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(spacing.md))
        Text(
            text = if (documentCount > 1) "Hỏi đáp đối chiếu $documentCount tài liệu" else "Sẵn sàng hỏi đáp tài liệu",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Câu trả lời được trích xuất từ nội dung PDF kèm số trang để bạn kiểm chứng tức thì.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (enabled && prompts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(spacing.xl))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                prompts.forEach { prompt ->
                    SuggestionChip(
                        onClick = { onPromptClick(prompt) },
                        label = {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        shape = MaterialTheme.shapes.small
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamingAssistantBubble(
    text: String,
    statusMessage: String?,
    sources: List<com.example.studymind_frontend.feature.chat.domain.model.MessageSource>
) {
    val spacing = StudyMindThemeDefaults.spacing

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = statusMessage ?: "StudyMind AI đang trả lời...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (text.isNotEmpty()) {
                Spacer(modifier = Modifier.height(spacing.sm))
                MarkdownReader(markdown = "$text ▍")
            }

            if (sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(spacing.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sources.take(5).forEach { src ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "[${src.sourceOrder}] Tr.${src.pageNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposerArea(
    hasReadyDocument: Boolean,
    text: String,
    isGenerating: Boolean,
    isSending: Boolean,
    onTextChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onCancelStreaming: () -> Unit,
    onSelectDocumentsClick: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding()
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (!hasReadyDocument) {
                InlineNoticeBanner(
                    message = "Không còn tài liệu sẵn sàng để hỏi đáp trong hội thoại này.",
                    tone = NoticeTone.WARNING,
                    actionLabel = "Chọn tài liệu",
                    onActionClick = onSelectDocumentsClick,
                    modifier = Modifier.padding(spacing.md)
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md, vertical = spacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = onTextChange,
                            modifier = Modifier.weight(1f),
                            enabled = !isGenerating,
                            placeholder = {
                                Text(
                                    text = "Đặt câu hỏi về tài liệu...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            maxLines = 5,
                            shape = MaterialTheme.shapes.large
                        )

                        if (isSending) {
                            FilledIconButton(
                                onClick = onCancelStreaming,
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Dừng tạo câu trả lời",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            FilledIconButton(
                                onClick = onSendClick,
                                enabled = !isGenerating && text.isNotBlank(),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Gửi câu hỏi",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (text.length > 1600) {
                        Text(
                            text = "${text.length}/${ChatValidation.MAX_QUESTION_LENGTH}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (text.length >= ChatValidation.MAX_QUESTION_LENGTH) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(top = 4.dp, end = 56.dp)
                        )
                    }
                }
            }
        }
    }
}
