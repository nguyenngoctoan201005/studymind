package com.example.studymind_frontend.feature.subject.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.flashcard.presentation.GenerateFlashcardsBottomSheet
import com.example.studymind_frontend.feature.practice.presentation.DocumentStudyActionEvent
import com.example.studymind_frontend.feature.practice.presentation.DocumentStudyActionsViewModel
import com.example.studymind_frontend.feature.quiz.presentation.GenerateQuizBottomSheet
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.ui.components.ShimmerListPlaceholder
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindSearchBar
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import com.example.studymind_frontend.ui.theme.SubjectColorPalette

/**
 * S05: Subject Management Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectsScreen(
    onNavigateBack: () -> Unit,
    onSelectSubjectForFilter: (subjectId: String) -> Unit,
    onSubjectsChanged: () -> Unit,
    onOpenQuizPlayer: (quizId: String) -> Unit = {},
    onOpenFlashcardDeck: (deckId: String) -> Unit = {},
    onShowSnackbar: (String) -> Unit,
    viewModel: SubjectsViewModel = hiltViewModel(),
    studyActionsViewModel: DocumentStudyActionsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val studyActionsState by studyActionsViewModel.uiState.collectAsStateWithLifecycle()
    val pagingItems = viewModel.pagedSubjects.collectAsLazyPagingItems()
    var showSortMenu by remember { mutableStateOf(false) }
    var activeStudySubject by remember { mutableStateOf<Subject?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SubjectsEvent.ShowMessage -> onShowSnackbar(event.message)
                SubjectsEvent.RefreshList -> pagingItems.refresh()
                SubjectsEvent.NotifySubjectsChanged -> onSubjectsChanged()
            }
        }
    }

    LaunchedEffect(studyActionsViewModel) {
        studyActionsViewModel.events.collect { event ->
            when (event) {
                is DocumentStudyActionEvent.QuizCreated -> {
                    activeStudySubject = null
                    onOpenQuizPlayer(event.quizId)
                }
                is DocumentStudyActionEvent.DeckCreated -> {
                    activeStudySubject = null
                    onOpenFlashcardDeck(event.deckId)
                }
                is DocumentStudyActionEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    val spacing = StudyMindThemeDefaults.spacing

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Môn học",
                onNavigateBack = onNavigateBack,
                actions = {
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sắp xếp môn học"
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SubjectSortOption.entries.forEach { option ->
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
                onClick = viewModel::onOpenCreateDialog,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.large,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Tạo môn học", style = MaterialTheme.typography.labelLarge) }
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
                placeholder = "Tìm môn học...",
                modifier = Modifier.padding(
                    horizontal = spacing.screenPadding,
                    vertical = spacing.md
                )
            )

            val isRefreshing = pagingItems.loadState.refresh is LoadState.Loading && pagingItems.itemCount > 0

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { pagingItems.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                SubjectsListBody(
                    pagingItems = pagingItems,
                    hasSearchQuery = uiState.searchQuery.isNotBlank(),
                    onSubjectClick = { onSelectSubjectForFilter(it.id) },
                    onEditClick = viewModel::onOpenEditDialog,
                    onDeleteClick = viewModel::onRequestDeleteSubject,
                    onGenerateQuizClick = { subject ->
                        activeStudySubject = subject
                        studyActionsViewModel.openQuizSheet()
                    },
                    onGenerateFlashcardsClick = { subject ->
                        activeStudySubject = subject
                        studyActionsViewModel.openFlashcardsSheet()
                    },
                    onCreateClick = viewModel::onOpenCreateDialog,
                    onClearSearch = { viewModel.onSearchQueryChange("") }
                )
            }
        }
    }

    // DG03: Create / Edit Subject
    uiState.editorDialog?.let { dialogState ->
        SubjectEditorDialog(
            state = dialogState,
            onNameChange = viewModel::onEditorNameChange,
            onDescriptionChange = viewModel::onEditorDescriptionChange,
            onExamDateChange = viewModel::onEditorExamDateChange,
            onTargetWeeklyMinutesChange = viewModel::onEditorTargetWeeklyMinutesChange,
            onConfirm = viewModel::onSubmitEditorDialog,
            onDismiss = viewModel::onDismissEditorDialog
        )
    }

    // DG04: Delete Subject
    uiState.deletingSubject?.let { subject ->
        DeleteSubjectDialog(
            subject = subject,
            isDeleting = uiState.isDeleting,
            onConfirm = viewModel::onConfirmDeleteSubject,
            onDismiss = viewModel::onDismissDeleteDialog
        )
    }

    // Subject-level AI Quiz Generator Sheet
    val studySubject = activeStudySubject
    if (studyActionsState.showGenerateQuizSheet && studySubject != null) {
        GenerateQuizBottomSheet(
            documentTitle = "Môn: ${studySubject.name}",
            totalPages = null,
            isGenerating = studyActionsState.isGeneratingQuiz,
            errorMessage = studyActionsState.quizError,
            showPageRange = false,
            onConfirm = { count, diff, _, _ ->
                studyActionsViewModel.generateQuiz(
                    subjectId = studySubject.id,
                    questionCount = count,
                    difficulty = diff
                )
            },
            onDismiss = {
                studyActionsViewModel.dismissQuizSheet()
                activeStudySubject = null
            }
        )
    }

    // Subject-level AI Flashcards Generator Sheet
    if (studyActionsState.showGenerateFlashcardsSheet && studySubject != null) {
        GenerateFlashcardsBottomSheet(
            documentTitle = "Môn: ${studySubject.name}",
            totalPages = null,
            isGenerating = studyActionsState.isGeneratingFlashcards,
            errorMessage = studyActionsState.flashcardsError,
            showPageRange = false,
            onConfirm = { count, _, _ ->
                studyActionsViewModel.generateFlashcards(
                    subjectId = studySubject.id,
                    cardCount = count
                )
            },
            onDismiss = {
                studyActionsViewModel.dismissFlashcardsSheet()
                activeStudySubject = null
            }
        )
    }
}

@Composable
private fun SubjectsListBody(
    pagingItems: LazyPagingItems<Subject>,
    hasSearchQuery: Boolean,
    onSubjectClick: (Subject) -> Unit,
    onEditClick: (Subject) -> Unit,
    onDeleteClick: (Subject) -> Unit,
    onGenerateQuizClick: (Subject) -> Unit,
    onGenerateFlashcardsClick: (Subject) -> Unit,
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
                    title = "Không tải được danh sách môn học",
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
                if (hasSearchQuery) {
                    StateFeedbackView(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Không tìm thấy môn học khớp",
                        description = "Thử tìm kiếm bằng từ khóa khác hoặc xóa bộ lọc.",
                        actionLabel = "Xóa từ khóa",
                        onActionClick = onClearSearch
                    )
                } else {
                    StateFeedbackView(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Chưa có môn học nào",
                        description = "Tạo môn học để sắp xếp giáo trình và tài liệu PDF gọn gàng hơn.",
                        actionLabel = "Tạo môn học đầu tiên",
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
                    val subject = pagingItems[index]
                    if (subject != null) {
                        SubjectCard(
                            subject = subject,
                            onClick = { onSubjectClick(subject) },
                            onEditClick = { onEditClick(subject) },
                            onDeleteClick = { onDeleteClick(subject) },
                            onGenerateQuizClick = { onGenerateQuizClick(subject) },
                            onGenerateFlashcardsClick = { onGenerateFlashcardsClick(subject) }
                        )
                    }
                }

                when (val appendState = pagingItems.loadState.append) {
                    is LoadState.Loading -> {
                        item(key = "append_loading") {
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
                        item(key = "append_error") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.md),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = appendState.error.message ?: "Không tải thêm được dữ liệu",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubjectCard(
    subject: Subject,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onGenerateQuizClick: () -> Unit = {},
    onGenerateFlashcardsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val isDark = StudyMindThemeDefaults.isDarkTheme
    val accentColor = SubjectColorPalette.forSubjectId(subject.id, isDark)
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accentColor.accent)
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = spacing.md, top = spacing.md, bottom = spacing.md, end = spacing.xs),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!subject.description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = subject.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accentColor.container
                        ) {
                            Text(
                                text = "${subject.documentCount} tài liệu",
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor.accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        val daysUntil = subject.daysUntilExam
                        if (daysUntil != null && subject.examDate != null) {
                            val isUrgent = daysUntil in 0..7
                            val isPast = daysUntil < 0
                            val badgeBg = when {
                                isUrgent -> MaterialTheme.colorScheme.errorContainer
                                isPast -> MaterialTheme.colorScheme.surfaceVariant
                                else -> MaterialTheme.colorScheme.tertiaryContainer
                            }
                            val badgeFg = when {
                                isUrgent -> MaterialTheme.colorScheme.onErrorContainer
                                isPast -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onTertiaryContainer
                            }
                            val label = when {
                                daysUntil > 0L -> "Còn $daysUntil ngày thi"
                                daysUntil == 0L -> "Thi hôm nay"
                                else -> "Đã thi ${-daysUntil} ngày trước"
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = badgeBg
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Event,
                                        contentDescription = null,
                                        tint = badgeFg,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = badgeFg
                                    )
                                }
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Tác vụ môn học",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Tạo bài Quiz AI theo môn") },
                            leadingIcon = { Icon(Icons.Rounded.Quiz, contentDescription = null) },
                            enabled = subject.documentCount > 0,
                            onClick = {
                                showMenu = false
                                onGenerateQuizClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Tạo Flashcards AI theo môn") },
                            leadingIcon = { Icon(Icons.Rounded.Style, contentDescription = null) },
                            enabled = subject.documentCount > 0,
                            onClick = {
                                showMenu = false
                                onGenerateFlashcardsClick()
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Sửa môn học") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onEditClick()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Xóa môn học",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                showMenu = false
                                onDeleteClick()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "S05 SubjectCard - Light")
@Composable
private fun SubjectCardLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SubjectCard(
                    subject = Subject(
                        id = "sub-1",
                        name = "Cấu trúc dữ liệu & Giải thuật",
                        description = "Giáo trình, slide bài giảng và bài tập thực hành học kỳ 1.",
                        documentCount = 8,
                        createdAt = "2026-12-01T10:00:00Z",
                        updatedAt = "2026-12-01T10:00:00Z"
                    ),
                    onClick = {},
                    onEditClick = {},
                    onDeleteClick = {}
                )
                SubjectCard(
                    subject = Subject(
                        id = "sub-2",
                        name = "Hệ điều hành",
                        description = null,
                        documentCount = 0,
                        createdAt = "2026-12-01T10:00:00Z",
                        updatedAt = "2026-12-01T10:00:00Z"
                    ),
                    onClick = {},
                    onEditClick = {},
                    onDeleteClick = {}
                )
            }
        }
    }
}
