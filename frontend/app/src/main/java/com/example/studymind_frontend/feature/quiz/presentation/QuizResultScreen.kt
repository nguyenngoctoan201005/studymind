package com.example.studymind_frontend.feature.quiz.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.quiz.domain.model.QuizAnswerReview
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@Composable
fun QuizResultScreen(
    onNavigateBack: () -> Unit,
    onRetakeQuiz: (quizId: String) -> Unit,
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int) -> Unit,
    viewModel: QuizResultViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = StudyMindThemeDefaults.spacing
    val semantic = StudyMindThemeDefaults.semanticColors

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Kết quả Quiz",
                subtitle = uiState.result?.quizTitle,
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
                uiState.isLoading -> LoadingStateView(message = "Đang tải chi tiết kết quả...")

                uiState.errorMessage != null && uiState.result == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được kết quả",
                            description = uiState.errorMessage.orEmpty(),
                            actionLabel = "Thử lại",
                            onActionClick = viewModel::load,
                            isError = true
                        )
                    }
                }

                uiState.result != null -> {
                    val result = uiState.result!!
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(spacing.screenPadding),
                        verticalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        item(key = "score_header") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(spacing.lg),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "${result.score.toInt()}%",
                                        style = MaterialTheme.typography.displaySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Đúng ${result.correctCount}/${result.totalQuestions} câu • ${result.durationSeconds} giây",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(spacing.md))
                                    OutlinedButton(onClick = { onRetakeQuiz(result.quizId) }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Làm lại bộ đề này")
                                    }
                                }
                            }
                        }

                        items(result.answers, key = { it.questionId }) { item ->
                            QuizAnswerReviewCard(
                                item = item,
                                readyColor = semantic.ready,
                                onOpenDocumentAtPage = onOpenDocumentAtPage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuizAnswerReviewCard(
    item: QuizAnswerReview,
    readyColor: androidx.compose.ui.graphics.Color,
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int) -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    val letters = listOf("A", "B", "C", "D", "E", "F")
    val statusColor = if (item.isCorrect) readyColor else MaterialTheme.colorScheme.error

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(spacing.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Câu ${item.questionOrder}",
                    style = MaterialTheme.typography.labelLarge,
                    color = statusColor
                )
                Icon(
                    imageVector = if (item.isCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.questionText,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))

            val correctLabel = "${letters.getOrElse(item.correctOptionIndex) { "" }}. ${item.options.getOrElse(item.correctOptionIndex) { "" }}"
            Text(
                text = "Đáp án đúng: $correctLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = readyColor
            )
            if (!item.isCorrect) {
                val chosenLabel = item.selectedOptionIndex?.let { idx ->
                    "${letters.getOrElse(idx) { "" }}. ${item.options.getOrElse(idx) { "" }}"
                } ?: "Chưa chọn"
                Text(
                    text = "Bạn đã chọn: $chosenLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(spacing.md)) {
                    Text(
                        text = "Giải thích",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            val docId = item.sourceDocumentId
            val page = item.sourcePageNumber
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
                        Text("Xem lại ${item.sourceDocumentName ?: "tài liệu"} • Trang $page")
                    }
                )
            }
        }
    }
}
