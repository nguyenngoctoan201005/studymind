package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.presentation.StudyNoteCard
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

data class DocumentNotesTabUiState(
    val isLoading: Boolean = false,
    val loadedOnce: Boolean = false,
    val errorMessage: String? = null,
    val bookmarks: List<DocumentBookmark> = emptyList(),
    val notes: List<StudyNote> = emptyList()
)

@Composable
fun DocumentNotesTab(
    state: DocumentNotesTabUiState,
    onRetry: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onEditBookmark: (DocumentBookmark) -> Unit,
    onDeleteBookmark: (DocumentBookmark) -> Unit,
    onAddNoteClick: () -> Unit,
    onEditNote: (StudyNote) -> Unit,
    onTogglePinNote: (StudyNote) -> Unit,
    onDeleteNote: (StudyNote) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing

    when {
        state.isLoading && !state.loadedOnce -> {
            LoadingStateView(message = "Đang tải đánh dấu & ghi chú...")
        }

        state.errorMessage != null && state.bookmarks.isEmpty() && state.notes.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StateFeedbackView(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Không tải được ghi chú",
                    description = state.errorMessage,
                    actionLabel = "Thử lại",
                    onActionClick = onRetry,
                    isError = true
                )
            }
        }

        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(spacing.screenPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                // Section 1: Bookmarks
                item(key = "bookmarks_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bookmark,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Trang đã đánh dấu (${state.bookmarks.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (state.bookmarks.isEmpty()) {
                    item(key = "bookmarks_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Text(
                                text = "Chưa có trang nào được đánh dấu. Nhấn biểu tượng Bookmark trên thanh công cụ khi đọc PDF để lưu nhanh trang quan trọng.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(spacing.md)
                            )
                        }
                    }
                } else {
                    items(state.bookmarks, key = { "bm_${it.id}" }) { bookmark ->
                        Surface(
                            onClick = { onJumpToPage(bookmark.pageNumber) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.md, vertical = spacing.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Trang ${bookmark.pageNumber}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = bookmark.label ?: "Chạm để mở Trang ${bookmark.pageNumber}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (bookmark.label != null) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onEditBookmark(bookmark) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Sửa nhãn",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteBookmark(bookmark) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Xóa đánh dấu",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Study Notes
                item(key = "notes_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Ghi chú tài liệu (${state.notes.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        FilledTonalButton(
                            onClick = onAddNoteClick,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Thêm ghi chú", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (state.notes.isEmpty()) {
                    item(key = "notes_empty") {
                        StateFeedbackView(
                            icon = Icons.Rounded.EditNote,
                            title = "Chưa có ghi chú cho tài liệu này",
                            description = "Ghi chú kiến thức trọng tâm theo từng trang PDF hoặc lưu từ bản Tóm tắt AI / phòng Chat để ôn tập nhanh.",
                            actionLabel = "Tạo ghi chú đầu tiên",
                            onActionClick = onAddNoteClick
                        )
                    }
                } else {
                    items(state.notes, key = { "note_${it.id}" }) { note ->
                        StudyNoteCard(
                            note = note,
                            onEditClick = { onEditNote(note) },
                            onTogglePinClick = { onTogglePinNote(note) },
                            onDeleteClick = { onDeleteNote(note) },
                            onSourceClick = { _, page ->
                                if (page != null) onJumpToPage(page)
                            }
                        )
                    }
                }
            }
        }
    }
}
