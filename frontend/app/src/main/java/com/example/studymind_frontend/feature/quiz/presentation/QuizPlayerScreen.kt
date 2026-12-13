package com.example.studymind_frontend.feature.quiz.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@Composable
fun QuizPlayerScreen(
    onNavigateBack: () -> Unit,
    onNavigateToResult: (attemptId: String) -> Unit,
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int) -> Unit = { _, _ -> },
    onShowSnackbar: (String) -> Unit,
    viewModel: QuizPlayerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = StudyMindThemeDefaults.spacing
    val semantic = StudyMindThemeDefaults.semanticColors
    var showConfirmSubmit by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is QuizPlayerEvent.NavigateToResult -> onNavigateToResult(event.attemptId)
                is QuizPlayerEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = uiState.quiz?.title ?: "Làm bài Quiz",
                subtitle = if (uiState.totalQuestions > 0) {
                    "Câu ${uiState.currentIndex + 1}/${uiState.totalQuestions} • Đã chọn ${uiState.answeredCount}/${uiState.totalQuestions}"
                } else null,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoading -> LoadingStateView(message = "Đang chuẩn bị đề bài...")

                uiState.errorMessage != null && uiState.quiz == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được bài Quiz",
                            description = uiState.errorMessage.orEmpty(),
                            actionLabel = "Thử lại",
                            onActionClick = viewModel::loadAndStart,
                            isError = true
                        )
                    }
                }

                uiState.currentQuestion != null -> {
                    val question = uiState.currentQuestion!!
                    val selectedIdx = uiState.selectedAnswers[question.id]
                    val feedback = uiState.currentFeedback
                    val isCheckingThis = uiState.checkingQuestionId == question.id
                    val progress = (uiState.currentIndex + 1).toFloat() / uiState.totalQuestions.coerceAtLeast(1)

                    Column(modifier = Modifier.fillMaxSize()) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Instant-check mode toggle strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.screenPadding, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = uiState.instantCheckEnabled,
                                onClick = viewModel::onToggleInstantCheck,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (uiState.instantCheckEnabled) "Kiểm tra ngay: Bật" else "Kiểm tra ngay: Tắt",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )

                            if (uiState.instantCheckEnabled && feedback == null && selectedIdx != null) {
                                FilledTonalButton(
                                    onClick = viewModel::onCheckCurrentAnswer,
                                    enabled = !isCheckingThis && !uiState.isSubmitting,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    if (isCheckingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text("Kiểm tra đáp án", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = spacing.screenPadding, vertical = spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(spacing.lg)) {
                                    Text(
                                        text = "Câu ${question.questionOrder}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = question.questionText,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            val optionLetters = listOf("A", "B", "C", "D", "E", "F")
                            question.options.forEachIndexed { idx, optionText ->
                                val isSelected = selectedIdx == idx
                                val isCorrectOpt = feedback != null && idx == feedback.correctOptionIndex
                                val isWrongSelected = feedback != null && isSelected && !feedback.isCorrect

                                val containerColor = when {
                                    isCorrectOpt -> semantic.ready.copy(alpha = 0.14f)
                                    isWrongSelected -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else -> MaterialTheme.colorScheme.surface
                                }
                                val borderColor = when {
                                    isCorrectOpt -> semantic.ready
                                    isWrongSelected -> MaterialTheme.colorScheme.error
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }

                                Surface(
                                    onClick = { viewModel.onSelectOption(question.id, idx) },
                                    enabled = feedback == null && !uiState.isSubmitting,
                                    shape = MaterialTheme.shapes.medium,
                                    color = containerColor,
                                    border = BorderStroke(
                                        width = if (isSelected || isCorrectOpt) 1.5.dp else 1.dp,
                                        color = borderColor
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = spacing.md, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = when {
                                                isCorrectOpt -> semantic.ready
                                                isWrongSelected -> MaterialTheme.colorScheme.error
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.surfaceVariant
                                            }
                                        ) {
                                            Text(
                                                text = optionLetters.getOrElse(idx) { "${idx + 1}" },
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (isSelected || isCorrectOpt || isWrongSelected) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = optionText,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isCorrectOpt) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = semantic.ready,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        } else if (isWrongSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cancel,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        } else if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Instant Check Explanation & Source Page Jump Card
                            if (feedback != null) {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (feedback.isCorrect) semantic.ready else MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(spacing.md)) {
                                        Text(
                                            text = if (feedback.isCorrect) "Chính xác!" else "Chưa chính xác — Xem giải thích",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (feedback.isCorrect) semantic.ready else MaterialTheme.colorScheme.error
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = feedback.explanation,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val docId = feedback.sourceDocumentId
                                        val page = feedback.sourcePageNumber
                                        if (docId != null && page != null) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            AssistChip(
                                                onClick = { onOpenDocumentAtPage(docId, page) },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = {
                                                    Text("Xem lại ${feedback.sourceDocumentName ?: "tài liệu"} • Trang $page")
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = spacing.screenPadding, vertical = spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            OutlinedButton(
                                onClick = viewModel::onPrevious,
                                enabled = uiState.currentIndex > 0 && !uiState.isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Câu trước")
                            }

                            if (!uiState.isLastQuestion) {
                                Button(
                                    onClick = viewModel::onNext,
                                    enabled = !uiState.isSubmitting,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Câu tiếp")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        if (uiState.answeredCount < uiState.totalQuestions) {
                                            showConfirmSubmit = true
                                        } else {
                                            viewModel.onSubmit()
                                        }
                                    },
                                    enabled = !uiState.isSubmitting,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (uiState.isSubmitting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text("Nộp bài")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmSubmit) {
        val unanswered = uiState.totalQuestions - uiState.answeredCount
        AlertDialog(
            onDismissRequest = { showConfirmSubmit = false },
            title = { Text("Nộp bài Quiz?") },
            text = { Text("Bạn còn $unanswered câu chưa chọn đáp án. Bạn vẫn muốn nộp bài và xem kết quả chứ?") },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmSubmit = false
                        viewModel.onSubmit()
                    }
                ) { Text("Nộp bài") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSubmit = false }) { Text("Tiếp tục làm") }
            }
        )
    }
}
