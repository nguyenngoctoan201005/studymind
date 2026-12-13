package com.example.studymind_frontend.feature.chat.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.ui.components.DocumentSelectionRow
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindSearchBar
import com.example.studymind_frontend.ui.components.SubjectFilterChip
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Shared Multi-Document Picker Bottom Sheet powering both:
 * - BS05: Create New Conversation (with optional title input)
 * - BS06: Manage Conversation Document Scope (1..10 READY documents)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiDocumentPickerBottomSheet(
    sheetTitle: String,
    confirmLabel: String,
    documents: List<DocumentItem>,
    subjects: List<Subject>,
    selectedDocumentIds: List<String>,
    searchQuery: String,
    subjectFilter: SubjectFilter,
    isLoadingDocuments: Boolean,
    loadError: String?,
    isSubmitting: Boolean,
    submitError: String?,
    showTitleInput: Boolean = false,
    conversationTitle: String = "",
    titleError: String? = null,
    onTitleChange: (String) -> Unit = {},
    showStudyModeSelector: Boolean = false,
    selectedStudyMode: StudyMode = StudyMode.QA,
    onStudyModeChange: (StudyMode) -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onSubjectFilterChange: (SubjectFilter) -> Unit,
    onToggleDocument: (String) -> Unit,
    onRetryLoad: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    val subjectNameById = subjects.associate { it.id to it.name }
    val selectedSet = selectedDocumentIds.toSet()
    val maxDocs = ChatValidation.MAX_DOCUMENTS_PER_CONVERSATION
    val limitReached = selectedDocumentIds.size >= maxDocs

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.xl)
                .padding(bottom = spacing.lg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = sheetTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (selectedDocumentIds.isEmpty()) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    }
                ) {
                    Text(
                        text = "${selectedDocumentIds.size}/$maxDocs tài liệu",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selectedDocumentIds.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Chọn từ 1 đến $maxDocs tài liệu đã đạt trạng thái Sẵn sàng (READY).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!submitError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(spacing.sm))
                InlineNoticeBanner(message = submitError, tone = NoticeTone.ERROR)
            }

            if (showTitleInput) {
                Spacer(modifier = Modifier.height(spacing.md))
                OutlinedTextField(
                    value = conversationTitle,
                    onValueChange = onTitleChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmitting,
                    label = { Text("Tên hội thoại (tùy chọn)") },
                    placeholder = { Text("Tự đặt theo tài liệu nếu để trống") },
                    singleLine = true,
                    isError = titleError != null,
                    supportingText = titleError?.let { err -> { Text(err) } },
                    shape = MaterialTheme.shapes.medium
                )
            }

            if (showStudyModeSelector) {
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = "Chế độ học tập AI",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    items(StudyMode.entries, key = { it.name }) { mode ->
                        FilterChip(
                            selected = selectedStudyMode == mode,
                            onClick = { onStudyModeChange(mode) },
                            enabled = !isSubmitting,
                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
                Text(
                    text = selectedStudyMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(spacing.md))

            StudyMindSearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Tìm tài liệu để chọn..."
            )

            Spacer(modifier = Modifier.height(spacing.sm))

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                item(key = "picker_all") {
                    SubjectFilterChip(
                        label = "Tất cả",
                        selected = subjectFilter is SubjectFilter.All,
                        onClick = { onSubjectFilterChange(SubjectFilter.All) }
                    )
                }
                item(key = "picker_uncat") {
                    SubjectFilterChip(
                        label = "Chưa phân loại",
                        selected = subjectFilter is SubjectFilter.Uncategorized,
                        onClick = { onSubjectFilterChange(SubjectFilter.Uncategorized) }
                    )
                }
                items(items = subjects, key = { "picker_sub_${it.id}" }) { subject ->
                    SubjectFilterChip(
                        label = subject.name,
                        subjectId = subject.id,
                        selected = (subjectFilter as? SubjectFilter.BySubject)?.subjectId == subject.id,
                        onClick = { onSubjectFilterChange(SubjectFilter.BySubject(subject.id)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 340.dp)
            ) {
                when {
                    isLoadingDocuments -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        }
                    }

                    loadError != null -> {
                        StateFeedbackView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Không tải được danh sách tài liệu",
                            description = loadError,
                            actionLabel = "Thử lại",
                            onActionClick = onRetryLoad,
                            isError = true
                        )
                    }

                    documents.isEmpty() -> {
                        StateFeedbackView(
                            icon = Icons.Rounded.Description,
                            title = "Chưa có tài liệu phù hợp",
                            description = "Hãy tải lên PDF và chờ xử lý đạt Sẵn sàng để bắt đầu hỏi đáp AI."
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 8.dp)
                        ) {
                            items(items = documents, key = { it.id }) { doc ->
                                DocumentSelectionRow(
                                    document = doc,
                                    subjectName = doc.subjectId?.let { subjectNameById[it] },
                                    selected = doc.id in selectedSet,
                                    selectionLimitReached = limitReached,
                                    onToggle = { onToggleDocument(doc.id) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSubmitting,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Hủy")
                }
                Button(
                    onClick = onConfirm,
                    enabled = !isSubmitting && selectedDocumentIds.isNotEmpty(),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1.5f)
                        .height(48.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

/**
 * BS07: Citation Preview Bottom Sheet.
 * Displays source index, documentName, pageNumber, qualitative semantic match level (NOT AI accuracy),
 * excerpt text, and CTA to jump directly into S06 PDF tab at `pageNumber` (hidden when `documentId == null`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitationPreviewBottomSheet(
    source: MessageSource,
    onOpenAtPage: (documentId: String, pageNumber: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    val semantic = StudyMindThemeDefaults.semanticColors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.xl)
                .padding(bottom = spacing.xl)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Nguồn trích dẫn [${source.sourceOrder}]",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = semantic.readyContainer
                ) {
                    Text(
                        text = source.matchLevelLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.ready,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.sm))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = source.documentName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Trang ${source.pageNumber}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(spacing.md))

            Text(
                text = "Đoạn trích từ tài liệu",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(spacing.xs))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                SelectionContainer {
                    Text(
                        text = source.excerpt.ifBlank { "Không có nội dung trích đoạn." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(spacing.lg)
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))

            val docId = source.documentId
            if (docId != null) {
                Button(
                    onClick = { onOpenAtPage(docId, source.pageNumber) },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Mở tại Trang ${source.pageNumber}")
                }
            } else {
                InlineNoticeBanner(
                    message = "Tài liệu gốc đã bị xóa khỏi thư viện. Đoạn trích dẫn trên được lưu giữ để bạn đối chiếu lịch sử.",
                    tone = NoticeTone.WARNING
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyModePickerBottomSheet(
    currentMode: StudyMode,
    isUpdating: Boolean,
    onSelectMode: (StudyMode) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing

    ModalBottomSheet(
        onDismissRequest = { if (!isUpdating) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.xl)
                .padding(bottom = spacing.lg)
        ) {
            Text(
                text = "Chế độ học tập AI",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Chọn phong cách AI đồng hành cho các câu trả lời tiếp theo trong phòng chat này.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(spacing.md))

            StudyMode.entries.forEach { mode ->
                val selected = mode == currentMode
                Surface(
                    onClick = { if (!isUpdating) onSelectMode(mode) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { if (!isUpdating) onSelectMode(mode) },
                            enabled = !isUpdating
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
