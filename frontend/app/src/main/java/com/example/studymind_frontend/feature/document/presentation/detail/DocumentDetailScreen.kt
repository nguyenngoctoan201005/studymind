package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.chat.presentation.components.CreateConversationSheetHost
import com.example.studymind_frontend.feature.chat.presentation.components.CreateConversationViewModel
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.feature.document.presentation.components.AssignSubjectBottomSheet
import com.example.studymind_frontend.feature.document.presentation.components.DeleteDocumentDialog
import com.example.studymind_frontend.feature.document.presentation.components.RenameDocumentDialog
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.navigation.DocumentDetailTab
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * S06: Document Detail Screen (PDF Viewer / AI Summary / Related Chats).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentDetailScreen(
    onNavigateBack: () -> Unit,
    onLibraryChanged: () -> Unit,
    onOpenChatRoom: (conversationId: String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: DocumentDetailViewModel = hiltViewModel(),
    createConversationViewModel: CreateConversationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    var chatsRefreshCounter by remember { mutableIntStateOf(0) }

    // Lifecycle-safe status polling
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setPollingActive(true)
                Lifecycle.Event.ON_STOP -> viewModel.setPollingActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.setPollingActive(true)
        }
        onDispose {
            viewModel.setPollingActive(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DocumentDetailEvent.ShowMessage -> onShowSnackbar(event.message)
                DocumentDetailEvent.NotifyLibraryChanged -> onLibraryChanged()
                DocumentDetailEvent.NavigateBackAfterDelete -> onNavigateBack()
            }
        }
    }

    val document = uiState.document
    val statusLabel = when (document?.status) {
        DocumentStatus.READY -> "Sẵn sàng"
        DocumentStatus.PROCESSING -> "Đang xử lý"
        DocumentStatus.UPLOADED -> "Chờ xử lý"
        DocumentStatus.FAILED -> "Xử lý thất bại"
        null -> null
    }
    val topBarSubtitle = listOfNotNull(
        uiState.subjectName ?: if (document != null) "Chưa phân loại" else null,
        statusLabel
    ).joinToString(" • ").ifEmpty { null }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = document?.title ?: "Chi tiết tài liệu",
                subtitle = topBarSubtitle,
                onNavigateBack = onNavigateBack,
                showDivider = false,
                actions = {
                    if (document != null) {
                        IconButton(
                            onClick = viewModel::onDownloadPdf,
                            enabled = !uiState.isDownloadingPdf
                        ) {
                            if (uiState.isDownloadingPdf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Tải xuống PDF"
                                )
                            }
                        }

                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Tác vụ tài liệu"
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Đổi tên") },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onOpenRenameDialog()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Đổi môn học") },
                                    leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onOpenAssignSubjectSheet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Tải xuống PDF") },
                                    leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                    enabled = !uiState.isDownloadingPdf,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onDownloadPdf()
                                    }
                                )
                                HorizontalDivider()
                                val isProcessing = document.status == DocumentStatus.PROCESSING
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isProcessing) "Đang xử lý (chưa thể xóa)" else "Xóa tài liệu",
                                            color = if (isProcessing) {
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
                                            tint = if (isProcessing) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    },
                                    enabled = !isProcessing,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.onRequestDeleteDocument()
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
                uiState.isLoadingDocument -> {
                    LoadingStateView(message = "Đang tải thông tin tài liệu...")
                }

                uiState.documentError != null && document == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được tài liệu",
                            description = uiState.documentError.orEmpty(),
                            actionLabel = "Thử lại",
                            onActionClick = viewModel::loadInitialData,
                            isError = true
                        )
                    }
                }

                document != null -> {
                    // Status Strip (shown ONLY when document is not READY)
                    if (document.status != DocumentStatus.READY) {
                        DocumentStatusStrip(
                            status = document.status,
                            errorMessage = uiState.statusErrorMessage,
                            showProcessNow = uiState.showProcessNowAction,
                            isBusy = uiState.isProcessingActionBusy,
                            onProcessNow = viewModel::onTriggerProcess,
                            onRetry = viewModel::onRetryProcessing
                        )
                    }

                    // 3 Fixed Tabs: Đọc PDF | Tóm tắt AI | Hội thoại
                    val tabs = listOf(
                        DocumentDetailTab.PDF to "Đọc PDF",
                        DocumentDetailTab.SUMMARY to "Tóm tắt AI",
                        DocumentDetailTab.CHATS to "Hội thoại"
                    )
                    val selectedIndex = tabs.indexOfFirst { it.first == uiState.selectedTab }.coerceAtLeast(0)

                    PrimaryTabRow(
                        selectedTabIndex = selectedIndex,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        tabs.forEachIndexed { index, (tab, label) ->
                            Tab(
                                selected = selectedIndex == index,
                                onClick = { viewModel.onSelectTab(tab) },
                                text = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                            )
                        }
                    }

                    // Tab Body
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (uiState.selectedTab) {
                            DocumentDetailTab.PDF -> {
                                PdfViewerTab(
                                    pdfState = uiState.pdfState,
                                    initialPage = uiState.initialPage,
                                    onRetryLoad = { viewModel.loadPdfPreview(forceRefresh = true) }
                                )
                            }

                            DocumentDetailTab.SUMMARY -> {
                                DocumentSummaryTab(
                                    documentStatus = document.status,
                                    state = uiState.summaryTab,
                                    onSelectSummaryType = viewModel::onSelectSummaryType,
                                    onGenerateSummary = viewModel::onGenerateSummary,
                                    onRetryLoad = viewModel::retryLoadCurrentSummary,
                                    onRequestDeleteSummary = viewModel::onRequestDeleteSummary,
                                    onCopiedFeedback = onShowSnackbar
                                )
                            }

                            DocumentDetailTab.CHATS -> {
                                DocumentChatsTab(
                                    documentId = document.id,
                                    documentStatus = document.status,
                                    refreshTrigger = chatsRefreshCounter,
                                    onOpenChatRoom = onOpenChatRoom,
                                    onStartNewConversation = {
                                        createConversationViewModel.open(preselectedDocumentId = document.id)
                                    },
                                    onShowSnackbar = onShowSnackbar
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // DG05: Delete Summary Dialog
    if (uiState.showDeleteSummaryDialog) {
        DeleteSummaryDialog(
            currentSummaryType = uiState.summaryTab.selectedType,
            isDeleting = uiState.isDeletingSummary,
            onConfirm = viewModel::onConfirmDeleteSummary,
            onDismiss = viewModel::onDismissDeleteSummaryDialog
        )
    }

    // Reused DG01: Rename Document
    uiState.renameDialog?.let { dialogState ->
        RenameDocumentDialog(
            state = dialogState,
            onTitleChange = viewModel::onRenameTitleChange,
            onConfirm = viewModel::onConfirmRename,
            onDismiss = viewModel::onDismissRenameDialog
        )
    }

    // Reused BS04: Assign Subject
    if (uiState.showAssignSubjectSheet && document != null) {
        AssignSubjectBottomSheet(
            document = document,
            subjects = uiState.subjects,
            isAssigning = uiState.isAssigningSubject,
            onSelectSubject = viewModel::onAssignSubjectSelected,
            onDismiss = viewModel::onDismissAssignSubjectSheet
        )
    }

    // Reused DG02: Delete Document
    if (uiState.showDeleteDocumentDialog && document != null) {
        DeleteDocumentDialog(
            document = document,
            isDeleting = uiState.isDeletingDocument,
            onConfirm = viewModel::onConfirmDeleteDocument,
            onDismiss = viewModel::onDismissDeleteDocumentDialog
        )
    }

    // BS05: Create Conversation preselected with this document
    CreateConversationSheetHost(
        viewModel = createConversationViewModel,
        onConversationCreated = { conversationId ->
            chatsRefreshCounter++
            onOpenChatRoom(conversationId)
        }
    )
}

@Composable
private fun DocumentStatusStrip(
    status: DocumentStatus,
    errorMessage: String?,
    showProcessNow: Boolean,
    isBusy: Boolean,
    onProcessNow: () -> Unit,
    onRetry: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    val (tone, message, actionLabel, action) = when (status) {
        DocumentStatus.UPLOADED -> Quad(
            NoticeTone.INFO,
            if (showProcessNow) {
                "Tài liệu đang chờ xử lý trong hàng đợi."
            } else {
                "Tài liệu vừa tải lên và đang chờ hệ thống tự động xử lý..."
            },
            if (showProcessNow && !isBusy) "Xử lý ngay" else null,
            onProcessNow
        )

        DocumentStatus.PROCESSING -> Quad(
            NoticeTone.WARNING,
            "Đang trích xuất văn bản và lập chỉ mục AI. Bạn vẫn có thể đọc PDF trong lúc chờ.",
            null,
            {}
        )

        DocumentStatus.FAILED -> {
            val detail = when {
                DocumentValidation.isLikelyUnrecoverablePdfError(errorMessage) ->
                    "Xử lý thất bại: ${errorMessage ?: "PDF không có văn bản"}. Hãy tải lên bản PDF có thể bôi đen chữ."
                !errorMessage.isNullOrBlank() ->
                    "Xử lý thất bại: $errorMessage"
                else ->
                    "Quá trình xử lý tài liệu gặp lỗi. Bạn có thể thử xử lý lại."
            }
            Quad(
                NoticeTone.ERROR,
                detail,
                if (!isBusy) "Thử lại" else null,
                onRetry
            )
        }

        DocumentStatus.READY -> return
    }

    InlineNoticeBanner(
        message = message,
        tone = tone,
        actionLabel = actionLabel,
        onActionClick = if (actionLabel != null) action else null,
        modifier = Modifier.padding(horizontal = spacing.screenPadding, vertical = spacing.xs)
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
