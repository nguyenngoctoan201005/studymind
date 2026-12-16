package com.example.studymind_frontend.feature.flashcard.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardItem
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardReviewRating
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@Composable
fun FlashcardReviewScreen(
    onNavigateBack: () -> Unit,
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int) -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: FlashcardReviewViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = StudyMindThemeDefaults.spacing

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FlashcardReviewEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Ôn tập Flashcards (SM-2)",
                subtitle = if (uiState.queue.isNotEmpty() && !uiState.isCompleted) {
                    "Thẻ ${uiState.currentIndex + 1}/${uiState.queue.size} • ${uiState.currentCard?.deckTitle.orEmpty()}"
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
                uiState.isLoading -> LoadingStateView(message = "Đang tải hàng đợi thẻ cần ôn...")

                uiState.errorMessage != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được thẻ ôn tập",
                            description = uiState.errorMessage.orEmpty(),
                            actionLabel = "Thử lại",
                            onActionClick = viewModel::loadDueQueue,
                            isError = true
                        )
                    }
                }

                uiState.isCompleted -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.CheckCircleOutline,
                            title = if (uiState.reviewedCount > 0) "Hoàn thành phiên ôn tập!" else "Không có thẻ đến hạn",
                            description = if (uiState.reviewedCount > 0) {
                                "Bạn đã ôn xong ${uiState.reviewedCount} thẻ ghi nhớ. Thuật toán SM-2 đã tự động lên lịch lần ôn tiếp theo."
                            } else {
                                "Tất cả thẻ ghi nhớ của bạn đều đã được ôn đúng lịch. Hãy quay lại sau hoặc tạo thêm bộ thẻ mới từ tài liệu."
                            },
                            actionLabel = "Quay lại",
                            onActionClick = onNavigateBack
                        )
                    }
                }

                uiState.currentCard != null -> {
                    val card = uiState.currentCard!!
                    val progress = (uiState.currentIndex.toFloat() / uiState.queue.size.coerceAtLeast(1))

                    Column(modifier = Modifier.fillMaxSize()) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(spacing.screenPadding),
                            verticalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            FlipFlashcardView(
                                card = card,
                                isFlipped = uiState.isFlipped,
                                showHint = uiState.showHint,
                                onToggleFlip = viewModel::onToggleFlip,
                                onRevealHint = viewModel::onRevealHint,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )

                            val docId = card.sourceDocumentId
                            val page = card.sourcePageNumber
                            if (docId != null && page != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    AssistChip(
                                        onClick = { onOpenDocumentAtPage(docId, page) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.MenuBook,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text("Nguồn: ${card.sourceDocumentName ?: "Tài liệu"} • Trang $page") }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = spacing.screenPadding, vertical = spacing.md)
                        ) {
                            if (!uiState.isFlipped) {
                                Button(
                                    onClick = viewModel::onToggleFlip,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text("Hiện đáp án")
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Mức độ ghi nhớ của bạn?",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    )
                                    FlashcardReviewRating.entries.chunked(2).forEach { rowRatings ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowRatings.forEach { rating ->
                                                val days = card.previewIntervals[rating] ?: 1
                                                val container = when (rating) {
                                                    FlashcardReviewRating.AGAIN -> MaterialTheme.colorScheme.errorContainer
                                                    FlashcardReviewRating.HARD -> MaterialTheme.colorScheme.secondaryContainer
                                                    FlashcardReviewRating.GOOD -> MaterialTheme.colorScheme.primaryContainer
                                                    FlashcardReviewRating.EASY -> MaterialTheme.colorScheme.tertiaryContainer
                                                }
                                                val content = when (rating) {
                                                    FlashcardReviewRating.AGAIN -> MaterialTheme.colorScheme.onErrorContainer
                                                    FlashcardReviewRating.HARD -> MaterialTheme.colorScheme.onSecondaryContainer
                                                    FlashcardReviewRating.GOOD -> MaterialTheme.colorScheme.onPrimaryContainer
                                                    FlashcardReviewRating.EASY -> MaterialTheme.colorScheme.onTertiaryContainer
                                                }
                                                Surface(
                                                    onClick = { viewModel.onSubmitRating(rating) },
                                                    enabled = !uiState.isSubmittingRating,
                                                    shape = MaterialTheme.shapes.medium,
                                                    color = container,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            text = rating.label,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = content,
                                                            textAlign = TextAlign.Center,
                                                            maxLines = 1
                                                        )
                                                        Text(
                                                            text = formatFlashcardReviewInterval(days),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = content.copy(alpha = 0.88f),
                                                            textAlign = TextAlign.Center,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatFlashcardReviewInterval(days: Int): String = when {
    days <= 0 -> "Ôn lại hôm nay"
    days >= 365 && days % 365 == 0 -> "Ôn lại sau ${days / 365} năm"
    days >= 30 && days % 30 == 0 -> "Ôn lại sau ${days / 30} tháng"
    else -> "Ôn lại sau $days ngày"
}

@Composable
private fun FlipFlashcardView(
    card: FlashcardItem,
    isFlipped: Boolean,
    showHint: Boolean,
    onToggleFlip: () -> Unit,
    onRevealHint: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "flashcard_flip"
    )
    val showingBack = rotation > 90f

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (showingBack) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = 1.5.dp,
            color = if (showingBack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 12f * density
            }
            .clickable(onClick = onToggleFlip)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (showingBack) rotationY = 180f
                }
                .padding(spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (showingBack) "ĐÁP ÁN / ĐỊNH NGHĨA" else "CÂU HỎI / KHÁI NIỆM",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (showingBack) card.backText else card.frontText,
                    style = if (showingBack) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                if (!showingBack && !card.hint.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(spacing.lg))
                    if (showHint) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "Gợi ý: ${card.hint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        TextButton(onClick = onRevealHint) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Xem gợi ý")
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (showingBack) "Chạm vào thẻ để xem mặt trước" else "Chạm vào thẻ để lật xem đáp án",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
