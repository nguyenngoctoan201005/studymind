package com.example.studymind_frontend.feature.flashcard.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardItem
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@Composable
fun FlashcardDeckDetailScreen(
    onNavigateBack: () -> Unit,
    onStartReview: (deckId: String) -> Unit,
    onOpenDocumentAtPage: (documentId: String, pageNumber: Int) -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: FlashcardDeckDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = StudyMindThemeDefaults.spacing
    var showAddCardDialog by remember { mutableStateOf(false) }
    var showEditDeckDialog by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<FlashcardItem?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FlashcardDeckDetailEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    val deck = uiState.deck
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = deck?.title ?: "Bộ thẻ Flashcards",
                subtitle = deck?.let { "${it.totalCards} thẻ • ${it.dueCards} đến hạn" },
                onNavigateBack = onNavigateBack,
                actions = {
                    if (deck != null) {
                        IconButton(onClick = { showEditDeckDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Sửa bộ thẻ"
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (deck != null) {
                FloatingActionButton(onClick = { showAddCardDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Thêm thẻ mới")
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoading -> LoadingStateView(message = "Đang tải bộ thẻ...")

                uiState.errorMessage != null && deck == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được bộ thẻ",
                            description = uiState.errorMessage.orEmpty(),
                            actionLabel = "Thử lại",
                            onActionClick = viewModel::load,
                            isError = true
                        )
                    }
                }

                deck != null -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(spacing.screenPadding),
                        verticalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        item(key = "deck_header") {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(spacing.lg)) {
                                    if (!deck.description.isNullOrBlank()) {
                                        Text(
                                            text = deck.description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(spacing.sm))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Tổng: ${deck.totalCards}", style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            "Cần ôn: ${deck.dueCards}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text("Đã thuộc: ${deck.masteredCards}", style = MaterialTheme.typography.labelLarge)
                                    }
                                    Spacer(modifier = Modifier.height(spacing.md))
                                    Button(
                                        onClick = { onStartReview(deck.id) },
                                        enabled = deck.dueCards > 0,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            if (deck.dueCards > 0) "Ôn ngay ${deck.dueCards} thẻ đến hạn"
                                            else "Đã ôn hết thẻ hôm nay"
                                        )
                                    }
                                }
                            }
                        }

                        items(deck.cards, key = { it.id }) { card ->
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(spacing.lg)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = card.frontText,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = card.backText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { editingCard = card }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Sửa thẻ",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { viewModel.onDeleteCard(card.id) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Xóa thẻ",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = if (card.isDue) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            }
                                        ) {
                                            Text(
                                                text = if (card.isDue) {
                                                    "Đến hạn ôn"
                                                } else {
                                                    formatFlashcardReviewInterval(card.intervalDays)
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (card.isDue) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                        val docId = card.sourceDocumentId
                                        val page = card.sourcePageNumber
                                        if (docId != null && page != null) {
                                            AssistChip(
                                                onClick = { onOpenDocumentAtPage(docId, page) },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.MenuBook,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = "Trang $page",
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                }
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

    if (showAddCardDialog) {
        FlashcardEditorDialog(
            dialogTitle = "Thêm thẻ ghi nhớ",
            confirmLabel = "Thêm thẻ",
            initialFront = "",
            initialBack = "",
            initialHint = "",
            isSubmitting = uiState.isSubmittingCard,
            onConfirm = { front, back, hint ->
                showAddCardDialog = false
                viewModel.onAddCard(front, back, hint)
            },
            onDismiss = { showAddCardDialog = false }
        )
    }

    if (showEditDeckDialog && deck != null) {
        DeckEditorDialog(
            initialTitle = deck.title,
            initialDescription = deck.description.orEmpty(),
            isSubmitting = uiState.isSubmittingCard,
            onConfirm = { title, description ->
                showEditDeckDialog = false
                viewModel.onUpdateDeck(title, description)
            },
            onDismiss = { showEditDeckDialog = false }
        )
    }

    editingCard?.let { card ->
        FlashcardEditorDialog(
            dialogTitle = "Sửa thẻ ghi nhớ",
            confirmLabel = "Lưu thay đổi",
            initialFront = card.frontText,
            initialBack = card.backText,
            initialHint = card.hint.orEmpty(),
            isSubmitting = uiState.isSubmittingCard,
            onConfirm = { front, back, hint ->
                editingCard = null
                viewModel.onUpdateCard(card.id, front, back, hint)
            },
            onDismiss = { editingCard = null }
        )
    }
}

@Composable
private fun FlashcardEditorDialog(
    dialogTitle: String,
    confirmLabel: String,
    initialFront: String,
    initialBack: String,
    initialHint: String,
    isSubmitting: Boolean,
    onConfirm: (front: String, back: String, hint: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var front by remember(initialFront) { mutableStateOf(initialFront) }
    var back by remember(initialBack) { mutableStateOf(initialBack) }
    var hint by remember(initialHint) { mutableStateOf(initialHint) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = front,
                    onValueChange = { front = it },
                    label = { Text("Mặt trước (Câu hỏi / Khái niệm)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = back,
                    onValueChange = { back = it },
                    label = { Text("Mặt sau (Định nghĩa / Đáp án)") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    label = { Text("Gợi ý (tùy chọn)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(front, back, hint.ifBlank { null }) },
                enabled = front.isNotBlank() && back.isNotBlank() && !isSubmitting
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
private fun DeckEditorDialog(
    initialTitle: String,
    initialDescription: String,
    isSubmitting: Boolean,
    onConfirm: (title: String, description: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sửa bộ thẻ Flashcards") },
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
                onClick = { onConfirm(title, description.ifBlank { null }) },
                enabled = title.isNotBlank() && !isSubmitting
            ) { Text("Lưu") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}
