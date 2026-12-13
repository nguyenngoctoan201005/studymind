package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.feature.document.domain.model.DocumentExtractedPage
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.MarkdownReader
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface StructuredPagesUiState {
    data object Loading : StructuredPagesUiState
    data class Ready(val pages: List<DocumentExtractedPage>) : StructuredPagesUiState
    data class Error(val message: String) : StructuredPagesUiState
}

/**
 * Structured Document Reader for PPTX (slides) and DOCX (sections/pages) with full UX parity
 * to PdfViewerTab: auto-resume, citation jump, 1.5s debounced reading progress sync,
 * inline bookmark toggle, quick page note, and jump-to-page dialog.
 */
@Composable
fun StructuredDocumentViewerTab(
    sourceFormat: DocumentSourceFormat,
    documentStatus: DocumentStatus,
    state: StructuredPagesUiState,
    initialPage: Int? = null,
    jumpTrigger: Int = 0,
    bookmarkedPages: Set<Int> = emptySet(),
    onPageSettled: (Int) -> Unit = {},
    onToggleBookmark: (Int) -> Unit = {},
    onQuickNoteForPage: (Int) -> Unit = {},
    onRetryLoad: () -> Unit,
    onCopiedFeedback: (String) -> Unit = {}
) {
    val unitLabel = if (sourceFormat == DocumentSourceFormat.PPTX) "Slide" else "Phần"

    if (documentStatus == DocumentStatus.UPLOADED || documentStatus == DocumentStatus.PROCESSING) {
        LoadingStateView(message = "Đang trích xuất nội dung ${sourceFormat.label}...")
        return
    }

    when (state) {
        StructuredPagesUiState.Loading -> {
            LoadingStateView(message = "Đang tải nội dung ${sourceFormat.label}...")
        }

        is StructuredPagesUiState.Error -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StateFeedbackView(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Không tải được nội dung ${sourceFormat.label}",
                    description = state.message,
                    actionLabel = "Thử lại",
                    onActionClick = onRetryLoad,
                    isError = true
                )
            }
        }

        is StructuredPagesUiState.Ready -> {
            val pages = state.pages
            if (pages.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    StateFeedbackView(
                        icon = Icons.Rounded.Description,
                        title = "Chưa có trang trích xuất",
                        description = "Tài liệu chưa có nội dung hiển thị. Thử làm mới hoặc xử lý lại tài liệu.",
                        actionLabel = "Tải lại",
                        onActionClick = onRetryLoad
                    )
                }
                return
            }

            val spacing = StudyMindThemeDefaults.spacing
            val listState = rememberLazyListState()
            val scope = rememberCoroutineScope()
            var showJumpDialog by remember { mutableStateOf(false) }

            val currentPageNumber by remember(pages) {
                derivedStateOf {
                    val idx = listState.firstVisibleItemIndex.coerceIn(0, pages.lastIndex)
                    pages[idx].pageNumber
                }
            }

            // Auto-resume or jump to citation/bookmark page
            LaunchedEffect(pages.size, initialPage, jumpTrigger) {
                val targetPage = initialPage ?: return@LaunchedEffect
                val targetIdx = pages.indexOfFirst { it.pageNumber == targetPage }
                    .takeIf { it >= 0 }
                    ?: (targetPage - 1).coerceIn(0, pages.lastIndex)
                listState.scrollToItem(targetIdx)
            }

            // 1.5s debounced reading progress sync
            LaunchedEffect(currentPageNumber) {
                delay(1_500L)
                onPageSettled(currentPageNumber)
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = spacing.screenPadding,
                        end = spacing.screenPadding,
                        top = spacing.md,
                        bottom = 84.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.md)
                ) {
                    items(pages, key = { it.pageNumber }) { page ->
                        val isBookmarked = page.pageNumber in bookmarkedPages
                        StructuredPageCard(
                            unitLabel = unitLabel,
                            page = page,
                            isBookmarked = isBookmarked,
                            onToggleBookmark = { onToggleBookmark(page.pageNumber) },
                            onQuickNote = { onQuickNoteForPage(page.pageNumber) },
                            onCopiedFeedback = onCopiedFeedback
                        )
                    }
                }

                // Floating bottom toolbar matching PdfViewerTab
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = spacing.md)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val isCurrentBookmarked = currentPageNumber in bookmarkedPages
                        IconButton(
                            onClick = { onToggleBookmark(currentPageNumber) },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = if (isCurrentBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = if (isCurrentBookmarked) "Sửa dấu trang" else "Đánh dấu trang",
                                tint = if (isCurrentBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        TextButton(
                            onClick = { showJumpDialog = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$unitLabel $currentPageNumber / ${pages.last().pageNumber}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = { onQuickNoteForPage(currentPageNumber) },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = "Ghi chú nhanh cho $unitLabel $currentPageNumber",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (showJumpDialog) {
                var pageInput by remember { mutableStateOf(currentPageNumber.toString()) }
                val maxPage = pages.last().pageNumber
                AlertDialog(
                    onDismissRequest = { showJumpDialog = false },
                    title = { Text("Đi đến $unitLabel") },
                    text = {
                        OutlinedTextField(
                            value = pageInput,
                            onValueChange = { value -> pageInput = value.filter(Char::isDigit) },
                            label = { Text("Số $unitLabel (1–$maxPage)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val parsed = pageInput.toIntOrNull()
                                if (parsed != null && parsed in 1..maxPage) {
                                    val idx = pages.indexOfFirst { it.pageNumber == parsed }
                                        .takeIf { it >= 0 }
                                        ?: (parsed - 1).coerceIn(0, pages.lastIndex)
                                    scope.launch { listState.animateScrollToItem(idx) }
                                }
                                showJumpDialog = false
                            }
                        ) { Text("Chuyển đến") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showJumpDialog = false }) { Text("Hủy") }
                    }
                )
            }
        }
    }
}

@Composable
private fun StructuredPageCard(
    unitLabel: String,
    page: DocumentExtractedPage,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onQuickNote: () -> Unit,
    onCopiedFeedback: (String) -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isBookmarked) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(spacing.lg)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "$unitLabel ${page.pageNumber}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "Đánh dấu $unitLabel ${page.pageNumber}",
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onQuickNote,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = "Ghi chú $unitLabel ${page.pageNumber}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.sm))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(spacing.sm))

            MarkdownReader(
                markdown = page.content,
                onCodeCopied = { onCopiedFeedback("Đã sao chép vào bộ nhớ tạm.") }
            )
        }
    }
}
