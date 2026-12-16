package com.example.studymind_frontend.feature.document.presentation.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.example.studymind_frontend.feature.chat.presentation.components.CreateConversationSheetHost
import com.example.studymind_frontend.feature.chat.presentation.components.CreateConversationViewModel
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.document.presentation.components.AssignSubjectBottomSheet
import com.example.studymind_frontend.feature.document.presentation.components.DeleteDocumentDialog
import com.example.studymind_frontend.feature.document.presentation.components.DocumentActionsBottomSheet
import com.example.studymind_frontend.feature.document.presentation.components.DocumentFilterSortBottomSheet
import com.example.studymind_frontend.feature.document.presentation.components.DocumentPracticePickerBottomSheet
import com.example.studymind_frontend.feature.document.presentation.components.RenameDocumentDialog
import com.example.studymind_frontend.feature.document.presentation.components.UploadPdfBottomSheet
import com.example.studymind_frontend.feature.flashcard.presentation.GenerateFlashcardsBottomSheet
import com.example.studymind_frontend.feature.practice.presentation.DocumentStudyActionEvent
import com.example.studymind_frontend.feature.practice.presentation.DocumentStudyActionsViewModel
import com.example.studymind_frontend.feature.quiz.presentation.GenerateQuizBottomSheet
import com.example.studymind_frontend.ui.components.DocumentCard
import com.example.studymind_frontend.ui.components.ShimmerListPlaceholder
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindSearchBar
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.components.SubjectFilterChip
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * S04: Library Screen (Bottom Navigation Tab 1 — Default screen after login).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    selectedSubjectIdResult: String?,
    subjectsChangedFlag: Boolean,
    onConsumeNavigationResults: () -> Unit,
    onOpenSubjects: () -> Unit,
    onOpenNotes: () -> Unit = {},
    onOpenDocumentDetail: (documentId: String) -> Unit,
    onOpenChatRoom: (conversationId: String) -> Unit,
    onOpenQuizPlayer: (quizId: String) -> Unit = {},
    onOpenFlashcardDeck: (deckId: String) -> Unit = {},
    onShowSnackbar: (message: String, actionLabel: String?, onAction: (() -> Unit)?) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
    createConversationViewModel: CreateConversationViewModel = hiltViewModel(),
    studyActionsViewModel: DocumentStudyActionsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val studyActionsState by studyActionsViewModel.uiState.collectAsStateWithLifecycle()
    var activeStudyDocument by remember { mutableStateOf<DocumentItem?>(null) }
    var practicePickerDocument by remember { mutableStateOf<DocumentItem?>(null) }
    val pagingItems = viewModel.pagedDocuments.collectAsLazyPagingItems()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()
    val spacing = StudyMindThemeDefaults.spacing

    // Collapse Extended FAB smoothly when scrolled past first item
    val isFabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40 }
    }

    // Consume results returned from S05 (Subjects)
    LaunchedEffect(selectedSubjectIdResult, subjectsChangedFlag) {
        if (selectedSubjectIdResult != null) {
            viewModel.onSubjectSelectedFromSubjectsScreen(selectedSubjectIdResult)
            onConsumeNavigationResults()
        } else if (subjectsChangedFlag) {
            viewModel.loadSubjects()
            pagingItems.refresh()
            onConsumeNavigationResults()
        }
    }

    // Lifecycle-safe Polling: starts on ON_START, immediately stops on ON_STOP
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

    // Feed currently loaded pending documents (UPLOADED / PROCESSING) to ViewModel polling registry
    val loadedPendingIds = remember(pagingItems.itemSnapshotList, uiState.statusOverlays) {
        pagingItems.itemSnapshotList.items
            .map { uiState.effectiveDocument(it) }
            .filter { it.status == DocumentStatus.UPLOADED || it.status == DocumentStatus.PROCESSING }
            .map { it.id }
            .toSet()
    }
    LaunchedEffect(loadedPendingIds) {
        viewModel.updateObservedPendingDocuments(loadedPendingIds)
    }

    LaunchedEffect(studyActionsViewModel) {
        studyActionsViewModel.events.collect { event ->
            when (event) {
                is DocumentStudyActionEvent.QuizCreated -> {
                    activeStudyDocument = null
                    onOpenQuizPlayer(event.quizId)
                }
                is DocumentStudyActionEvent.DeckCreated -> {
                    activeStudyDocument = null
                    onOpenFlashcardDeck(event.deckId)
                }
                is DocumentStudyActionEvent.ShowMessage -> {
                    onShowSnackbar(event.message, null, null)
                }
            }
        }
    }

    // One-shot ViewModel events
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                LibraryEvent.RefreshDocuments -> pagingItems.refresh()
                is LibraryEvent.ShowMessage -> {
                    val retryPayload = event.pendingSubjectRetry
                    onShowSnackbar(
                        event.message,
                        event.actionLabel,
                        if (retryPayload != null) {
                            { viewModel.retryAssignSubject(retryPayload) }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    // Android SAF Picker for PDF files (BS01)
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val selected = resolvePdfFileFromUri(context, uri)
            viewModel.onPdfSelected(selected)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Thư viện",
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        LibraryTopBarActionIcon(
                            tooltip = "Sổ tay ghi chú",
                            icon = Icons.Rounded.NoteAlt,
                            active = false,
                            onClick = onOpenNotes
                        )
                        LibraryTopBarActionIcon(
                            tooltip = "Quản lý môn học",
                            icon = Icons.Rounded.CollectionsBookmark,
                            active = false,
                            onClick = onOpenSubjects
                        )
                        LibraryTopBarActionIcon(
                            tooltip = "Lọc và sắp xếp",
                            icon = Icons.Rounded.Tune,
                            active = uiState.query.hasActiveFilterOrSort,
                            showBadge = uiState.query.hasActiveFilterOrSort,
                            onClick = viewModel::onOpenFilterSortSheet
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = viewModel::onOpenUploadSheet,
                expanded = isFabExpanded,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.large,
                icon = { Icon(Icons.Rounded.Add, contentDescription = "Tải tài liệu") },
                text = { Text("Tải tài liệu", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search bar
            StudyMindSearchBar(
                query = uiState.query.keyword,
                onQueryChange = viewModel::onSearchQueryChange,
                placeholder = "Tìm theo tiêu đề hoặc tên file...",
                modifier = Modifier
                    .padding(horizontal = spacing.screenPadding)
                    .padding(top = spacing.md, bottom = spacing.sm)
            )

            // Horizontal single-select Subject Chip Bar
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = spacing.screenPadding, vertical = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                item(key = "chip_all") {
                    SubjectFilterChip(
                        label = "Tất cả",
                        selected = uiState.query.subjectFilter is SubjectFilter.All,
                        onClick = { viewModel.onSelectSubjectFilter(SubjectFilter.All) }
                    )
                }
                item(key = "chip_uncategorized") {
                    SubjectFilterChip(
                        label = "Chưa phân loại",
                        selected = uiState.query.subjectFilter is SubjectFilter.Uncategorized,
                        onClick = { viewModel.onSelectSubjectFilter(SubjectFilter.Uncategorized) }
                    )
                }
                items(items = uiState.subjects, key = { "chip_sub_${it.id}" }) { subject ->
                    SubjectFilterChip(
                        label = subject.name,
                        subjectId = subject.id,
                        count = subject.documentCount,
                        selected = (uiState.query.subjectFilter as? SubjectFilter.BySubject)?.subjectId == subject.id,
                        onClick = { viewModel.onSelectSubjectFilter(SubjectFilter.BySubject(subject.id)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.xs))

            val isRefreshing = pagingItems.loadState.refresh is LoadState.Loading && pagingItems.itemCount > 0

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = viewModel::onPullToRefresh,
                modifier = Modifier.fillMaxSize()
            ) {
                LibraryDocumentsBody(
                    uiState = uiState,
                    pagingItems = pagingItems,
                    listState = listState,
                    onDocumentClick = { onOpenDocumentDetail(it.id) },
                    onMoreClick = viewModel::onOpenDocumentActions,
                    onAskAiClick = { doc -> createConversationViewModel.open(preselectedDocumentId = doc.id) },
                    onPracticeClick = { doc -> practicePickerDocument = doc },
                    onRetryClick = viewModel::onRetryProcessing,
                    onProcessNowClick = viewModel::onTriggerProcess,
                    onUploadClick = viewModel::onOpenUploadSheet,
                    onClearFilters = viewModel::onClearAllFilters
                )
            }
        }
    }

    // BS01: Upload Document Sheet (PDF, PPTX, DOCX)
    uiState.uploadSheet?.let { sheetState ->
        UploadPdfBottomSheet(
            state = sheetState,
            subjects = uiState.subjects,
            onPickFileClick = {
                pdfPickerLauncher.launch(
                    arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    )
                )
            },
            onTitleChange = viewModel::onUploadTitleChange,
            onSubjectSelected = viewModel::onUploadSubjectSelected,
            onConfirmUpload = { viewModel.onConfirmUpload(context.contentResolver) },
            onDismiss = viewModel::onDismissUploadSheet
        )
    }

    // BS02: Filter & Sort Sheet
    if (uiState.showFilterSortSheet) {
        DocumentFilterSortBottomSheet(
            currentStatus = uiState.query.statusFilter,
            currentSort = uiState.query.sort,
            onApply = viewModel::onApplyFilterSort,
            onDismiss = viewModel::onDismissFilterSortSheet
        )
    }

    // BS03: Document Quick Actions Sheet
    uiState.actionSheetDocument?.let { doc ->
        val effective = uiState.effectiveDocument(doc)
        DocumentActionsBottomSheet(
            document = effective,
            subjectName = effective.subjectId?.let { uiState.subjectNameById[it] },
            onRenameClick = { viewModel.onOpenRenameDialog(effective) },
            onAssignSubjectClick = { viewModel.onOpenAssignSubjectSheet(effective) },
            onAskAiClick = {
                viewModel.onDismissDocumentActions()
                createConversationViewModel.open(preselectedDocumentId = effective.id)
            },
            onCreateQuizClick = {
                viewModel.onDismissDocumentActions()
                activeStudyDocument = effective
                studyActionsViewModel.openQuizSheet()
            },
            onCreateFlashcardsClick = {
                viewModel.onDismissDocumentActions()
                activeStudyDocument = effective
                studyActionsViewModel.openFlashcardsSheet()
            },
            onProcessNowClick = { viewModel.onTriggerProcess(effective) },
            onRetryClick = { viewModel.onRetryProcessing(effective) },
            onDeleteClick = { viewModel.onRequestDeleteDocument(effective) },
            onDismiss = viewModel::onDismissDocumentActions
        )
    }

    // BS04: Assign Subject Sheet
    uiState.assignSubjectDocument?.let { doc ->
        AssignSubjectBottomSheet(
            document = doc,
            subjects = uiState.subjects,
            isAssigning = uiState.isAssigningSubject,
            onSelectSubject = viewModel::onAssignSubjectSelected,
            onDismiss = viewModel::onDismissAssignSubjectSheet
        )
    }

    // DG01: Rename Document Dialog
    uiState.renameDialog?.let { dialogState ->
        RenameDocumentDialog(
            state = dialogState,
            onTitleChange = viewModel::onRenameTitleChange,
            onConfirm = viewModel::onConfirmRename,
            onDismiss = viewModel::onDismissRenameDialog
        )
    }

    // DG02: Delete Document Dialog
    uiState.deleteDialogDocument?.let { doc ->
        DeleteDocumentDialog(
            document = doc,
            isDeleting = uiState.isDeletingDocument,
            onConfirm = viewModel::onConfirmDeleteDocument,
            onDismiss = viewModel::onDismissDeleteDialog
        )
    }

    // BS05: Create Conversation preselected from DocumentCard / BS03
    CreateConversationSheetHost(
        viewModel = createConversationViewModel,
        onConversationCreated = onOpenChatRoom
    )

    // Practice Picker Sheet (Quiz AI / Flashcards AI) from "Ôn tập" button on DocumentCard
    practicePickerDocument?.let { doc ->
        DocumentPracticePickerBottomSheet(
            documentTitle = doc.title,
            onCreateQuizClick = {
                practicePickerDocument = null
                activeStudyDocument = doc
                studyActionsViewModel.openQuizSheet()
            },
            onCreateFlashcardsClick = {
                practicePickerDocument = null
                activeStudyDocument = doc
                studyActionsViewModel.openFlashcardsSheet()
            },
            onDismiss = { practicePickerDocument = null }
        )
    }

    // AI Quiz Generator Sheet from DocumentCard / BS03
    val studyDoc = activeStudyDocument
    if (studyActionsState.showGenerateQuizSheet && studyDoc != null) {
        GenerateQuizBottomSheet(
            documentTitle = studyDoc.title,
            totalPages = studyDoc.totalPages,
            isGenerating = studyActionsState.isGeneratingQuiz,
            errorMessage = studyActionsState.quizError,
            onConfirm = { count, diff, from, to ->
                studyActionsViewModel.generateQuiz(
                    documentId = studyDoc.id,
                    questionCount = count,
                    difficulty = diff,
                    pageFrom = from,
                    pageTo = to
                )
            },
            onDismiss = {
                studyActionsViewModel.dismissQuizSheet()
                activeStudyDocument = null
            }
        )
    }

    // AI Flashcards Generator Sheet from BS03
    if (studyActionsState.showGenerateFlashcardsSheet && studyDoc != null) {
        GenerateFlashcardsBottomSheet(
            documentTitle = studyDoc.title,
            totalPages = studyDoc.totalPages,
            isGenerating = studyActionsState.isGeneratingFlashcards,
            errorMessage = studyActionsState.flashcardsError,
            onConfirm = { count, from, to ->
                studyActionsViewModel.generateFlashcards(
                    documentId = studyDoc.id,
                    cardCount = count,
                    pageFrom = from,
                    pageTo = to
                )
            },
            onDismiss = {
                studyActionsViewModel.dismissFlashcardsSheet()
                activeStudyDocument = null
            }
        )
    }
}

@Composable
private fun LibraryDocumentsBody(
    uiState: LibraryUiState,
    pagingItems: LazyPagingItems<DocumentItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onDocumentClick: (DocumentItem) -> Unit,
    onMoreClick: (DocumentItem) -> Unit,
    onAskAiClick: (DocumentItem) -> Unit,
    onPracticeClick: (DocumentItem) -> Unit,
    onRetryClick: (DocumentItem) -> Unit,
    onProcessNowClick: (DocumentItem) -> Unit,
    onUploadClick: () -> Unit,
    onClearFilters: () -> Unit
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
                    title = "Không tải được danh sách tài liệu",
                    description = refreshState.error.message
                        ?: "Vui lòng kiểm tra kết nối mạng và thử lại.",
                    actionLabel = "Thử lại",
                    onActionClick = { pagingItems.retry() },
                    isError = true
                )
            }
        }
        refreshState is LoadState.NotLoading && pagingItems.itemCount == 0 -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (uiState.query.hasAnyFilter) {
                    StateFeedbackView(
                        icon = Icons.Rounded.SearchOff,
                        title = "Không tìm thấy tài liệu khớp",
                        description = "Thử đổi từ khóa tìm kiếm hoặc bỏ các bộ lọc đang áp dụng.",
                        actionLabel = "Xóa bộ lọc",
                        onActionClick = onClearFilters
                    )
                } else {
                    StateFeedbackView(
                        icon = Icons.Rounded.Description,
                        title = "Chưa có tài liệu nào",
                        description = "Tải lên giáo trình PDF, slide PowerPoint (.pptx) hoặc tài liệu Word (.docx) để tóm tắt AI và hỏi đáp có trích dẫn.",
                        actionLabel = "Tải tài liệu đầu tiên",
                        onActionClick = onUploadClick
                    )
                }
            }
        }
        else -> {
            LazyColumn(
                state = listState,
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
                    val rawItem = pagingItems[index]
                    if (rawItem != null) {
                        val effective = uiState.effectiveDocument(rawItem)
                        DocumentCard(
                            document = effective,
                            subjectName = effective.subjectId?.let { uiState.subjectNameById[it] },
                            showProcessNowAction = uiState.showProcessNowFor(effective.id, effective.status),
                            errorMessageHint = uiState.errorMessageFor(effective.id),
                            isActionBusy = effective.id in uiState.busyDocumentIds,
                            onCardClick = { onDocumentClick(effective) },
                            onMoreClick = { onMoreClick(effective) },
                            onAskAiClick = { onAskAiClick(effective) },
                            onPracticeClick = { onPracticeClick(effective) },
                            onRetryClick = { onRetryClick(effective) },
                            onProcessNowClick = { onProcessNowClick(effective) }
                        )
                    }
                }

                when (val appendState = pagingItems.loadState.append) {
                    is LoadState.Loading -> {
                        item(key = "doc_append_loading") {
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
                        item(key = "doc_append_error") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.md),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = appendState.error.message ?: "Không tải thêm được tài liệu",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryTopBarActionIcon(
    tooltip: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    showBadge: Boolean = false,
    onClick: () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState()
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier.size(38.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
                contentColor = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        ) {
            BadgedBox(
                badge = {
                    if (showBadge) {
                        Badge(containerColor = MaterialTheme.colorScheme.primary)
                    }
                }
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = tooltip,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun resolvePdfFileFromUri(context: Context, uri: Uri): SelectedPdfFile {
    val mimeType = context.contentResolver.getType(uri)
    val defaultExt = (DocumentSourceFormat.fromMimeType(mimeType) ?: DocumentSourceFormat.PDF).extension
    var displayName = "document$defaultExt"
    var sizeBytes = -1L

    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0) {
                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
            }
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                sizeBytes = cursor.getLong(sizeIdx)
            }
        }
    }

    return SelectedPdfFile(
        uri = uri,
        fileName = displayName,
        mimeType = mimeType,
        sizeBytes = sizeBytes
    )
}
