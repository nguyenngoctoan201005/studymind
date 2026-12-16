package com.example.studymind_frontend.feature.practice.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckSummary
import com.example.studymind_frontend.feature.quiz.domain.model.QuizSummary
import com.example.studymind_frontend.feature.study.presentation.StudyDashboardOverviewContent
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.components.TopBarActionIconButton
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeHubScreen(
    onOpenDueReview: () -> Unit,
    onOpenDeckDetail: (deckId: String) -> Unit,
    onOpenQuizPlayer: (quizId: String) -> Unit,
    onOpenNotes: () -> Unit = {},
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int?) -> Unit = { _, _ -> },
    onOpenSubjects: () -> Unit = {},
    onShowSnackbar: (String) -> Unit,
    viewModel: PracticeHubViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val spacing = StudyMindThemeDefaults.spacing
    var showCreateDeckDialog by remember { mutableStateOf(false) }

    // Refresh stats whenever returning to the Practice tab
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.loadAll(isRefresh = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PracticeHubEvent.OpenQuizPlayer -> onOpenQuizPlayer(event.quizId)
                is PracticeHubEvent.OpenDeckDetail -> onOpenDeckDetail(event.deckId)
                is PracticeHubEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Ôn tập & Tiến độ",
                subtitle = "Thống kê học tập, Flashcards & Quiz",
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        TopBarActionIconButton(
                            tooltip = "Sổ tay ghi chú",
                            icon = Icons.Rounded.NoteAlt,
                            onClick = onOpenNotes
                        )
                        if (uiState.selectedTab == PracticeTab.FLASHCARDS) {
                            TopBarActionIconButton(
                                tooltip = "Tạo bộ thẻ mới",
                                icon = Icons.Rounded.Add,
                                onClick = { showCreateDeckDialog = true }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.loadAll(isRefresh = true) },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isLoading) {
                LoadingStateView(message = "Đang tải không gian ôn tập...")
            } else if (uiState.errorMessage != null && uiState.dashboard == null && uiState.decks.isEmpty() && uiState.quizzes.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    StateFeedbackView(
                        icon = Icons.Rounded.ErrorOutline,
                        title = "Không tải được dữ liệu ôn tập",
                        description = uiState.errorMessage.orEmpty(),
                        actionLabel = "Thử lại",
                        onActionClick = { viewModel.loadAll(isRefresh = false) },
                        isError = true
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(spacing.screenPadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    // Active Learning Quick Actions Banner
                    item(key = "quick_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Surface(
                                onClick = onOpenDueReview,
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(spacing.md)) {
                                    Icon(
                                        imageVector = Icons.Rounded.Style,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "${uiState.totalDueCards} thẻ đến hạn",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = if (uiState.totalDueCards > 0) "Chạm để ôn ngay" else "Đã hoàn thành",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    if (uiState.wrongQuestionsCount > 0) {
                                        viewModel.onStartWrongQuestionPractice()
                                    } else {
                                        onShowSnackbar("Bạn chưa có câu hỏi sai nào cần ôn lại.")
                                    }
                                },
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(spacing.md)) {
                                    if (uiState.isCreatingWrongQuiz) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Quiz,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "${uiState.wrongQuestionsCount} câu từng sai",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = if (uiState.wrongQuestionsCount > 0) "Luyện lại câu sai" else "Rất tốt!",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Segmented Tab Switcher
                    item(key = "tab_switcher") {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            PracticeTab.entries.forEachIndexed { idx, tab ->
                                SegmentedButton(
                                    selected = uiState.selectedTab == tab,
                                    onClick = { viewModel.onSelectTab(tab) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = PracticeTab.entries.size
                                    ),
                                    label = {
                                        val labelText = when (tab) {
                                            PracticeTab.OVERVIEW -> tab.label
                                            PracticeTab.FLASHCARDS -> "${tab.label} (${uiState.decks.size})"
                                            PracticeTab.QUIZZES -> "Quiz (${uiState.quizzes.size})"
                                        }
                                        Text(
                                            text = labelText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    when (uiState.selectedTab) {
                        PracticeTab.OVERVIEW -> {
                            val dashboard = uiState.dashboard
                            if (dashboard != null) {
                                item(key = "study_dashboard") {
                                    StudyDashboardOverviewContent(
                                        dashboard = dashboard,
                                        onOpenDocumentAtPage = onOpenDocumentAtPage,
                                        onOpenSubjects = onOpenSubjects
                                    )
                                }
                            } else {
                                item(key = "empty_dashboard") {
                                    StateFeedbackView(
                                        icon = Icons.Rounded.Insights,
                                        title = "Chưa tải được bảng tiến độ",
                                        description = "Kéo xuống để làm mới dữ liệu học tập của bạn.",
                                        actionLabel = "Tải lại",
                                        onActionClick = { viewModel.loadAll(isRefresh = true) }
                                    )
                                }
                            }
                        }

                        PracticeTab.FLASHCARDS -> {
                            if (uiState.decks.isEmpty()) {
                                item(key = "empty_decks") {
                                    StateFeedbackView(
                                        icon = Icons.Rounded.Style,
                                        title = "Chưa có bộ Flashcards nào",
                                        description = "Mở một tài liệu PDF đã sẵn sàng rồi chọn \"Tạo Flashcards AI\", hoặc bấm nút \"Flashcard\" trên câu trả lời trong phòng Chat.",
                                        actionLabel = "Tạo bộ thẻ thủ công",
                                        onActionClick = { showCreateDeckDialog = true }
                                    )
                                }
                            } else {
                                items(uiState.decks, key = { it.id }) { deck ->
                                    DeckSummaryCard(
                                        deck = deck,
                                        onClick = { onOpenDeckDetail(deck.id) },
                                        onDelete = { viewModel.onDeleteDeck(deck.id) }
                                    )
                                }
                            }
                        }

                        PracticeTab.QUIZZES -> {
                            if (uiState.quizzes.isEmpty()) {
                                item(key = "empty_quizzes") {
                                    StateFeedbackView(
                                        icon = Icons.Rounded.Quiz,
                                        title = "Chưa có bài Quiz nào",
                                        description = "Mở một tài liệu PDF đã sẵn sàng trong Thư viện và bấm \"Tạo Quiz AI\" để tự kiểm tra kiến thức kèm trích dẫn trang nguồn."
                                    )
                                }
                            } else {
                                items(uiState.quizzes, key = { it.id }) { quiz ->
                                    QuizSummaryCard(
                                        quiz = quiz,
                                        onClick = { onOpenQuizPlayer(quiz.id) },
                                        onDelete = { viewModel.onDeleteQuiz(quiz.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDeckDialog) {
        var title by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDeckDialog = false },
            title = { Text("Tạo bộ thẻ ghi nhớ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Tên bộ thẻ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Mô tả (tùy chọn)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDeckDialog = false
                        viewModel.onCreateManualDeck(title, description.ifBlank { null })
                    },
                    enabled = title.isNotBlank() && !uiState.isCreatingDeck
                ) { Text("Tạo bộ thẻ") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDeckDialog = false }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun DeckSummaryCard(
    deck: FlashcardDeckSummary,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.lg, top = spacing.md, end = spacing.xs, bottom = spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deck.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!deck.documentTitle.isNullOrBlank()) {
                    Text(
                        text = deck.documentTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${deck.totalCards} thẻ • ${deck.dueCards} đến hạn • ${deck.masteredCards} đã thuộc",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (deck.dueCards > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Xóa bộ thẻ",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QuizSummaryCard(
    quiz: QuizSummary,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.lg, top = spacing.md, end = spacing.xs, bottom = spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = quiz.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!quiz.documentTitle.isNullOrBlank()) {
                    Text(
                        text = quiz.documentTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                val bestLabel = quiz.bestScore?.let { " • Cao nhất ${it.toInt()}%" } ?: ""
                Text(
                    text = "${quiz.questionCount} câu • ${quiz.difficulty.label} • ${quiz.attemptCount} lượt làm$bestLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Xóa bài Quiz",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
