package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentSummary
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.MarkdownReader
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.ShimmerListPlaceholder
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

data class SummaryTabUiState(
    val selectedType: SummaryType = SummaryType.DETAILED,
    val isLoadingFromDb: Boolean = false,
    val isGenerating: Boolean = false,
    val generatingType: SummaryType? = null,
    val cachedSummaries: Map<SummaryType, DocumentSummary?> = emptyMap(),
    val loadedTypes: Set<SummaryType> = emptySet(),
    val loadError: String? = null,
    val generateError: String? = null,
    val isIndeterminateTimeout: Boolean = false
) {
    val currentSummary: DocumentSummary?
        get() = cachedSummaries[selectedType]
}

/**
 * Tab 2 of S06: AI Document Summary (SHORT / DETAILED / KEY_POINTS).
 * Locks all 3 segments while generation is in-flight to align with Backend document-level lock.
 */
@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentSummaryTab(
    documentStatus: DocumentStatus,
    state: SummaryTabUiState,
    onSelectSummaryType: (SummaryType) -> Unit,
    onGenerateSummary: (regenerate: Boolean) -> Unit,
    onRetryLoad: () -> Unit,
    onRequestDeleteSummary: () -> Unit,
    onCopiedFeedback: (String) -> Unit,
    onSaveSummaryAsNote: ((DocumentSummary) -> Unit)? = null,
    isSavingNote: Boolean = false,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val clipboard = LocalClipboardManager.current
    val summary = state.currentSummary
    val isReady = documentStatus == DocumentStatus.READY

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenPadding, vertical = spacing.md)
    ) {
        // 5-Mode Summary Chip Row: Ngắn gọn | Chi tiết | Ý chính | Thuật ngữ | Đề cương thi
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SummaryType.entries, key = { it.name }) { type ->
                FilterChip(
                    selected = state.selectedType == type,
                    onClick = { onSelectSummaryType(type) },
                    enabled = !state.isGenerating,
                    label = {
                        Text(
                            text = type.label,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.md))

        // Generating state banner/card (Map-Reduce transparent feedback)
        if (state.isGenerating) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(spacing.md))
                    Text(
                        text = "AI đang tổng hợp bản tóm tắt \"${(state.generatingType ?: state.selectedType).label}\"...",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tài liệu dài sẽ chạy tóm tắt nhiều bước (Map-Reduce) và có thể cần 30–120 giây. Các chế độ khác tạm khóa để tránh xung đột.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.md))
        }

        // Preserve old summary while surfacing regenerate/timeout errors cleanly
        if (!state.generateError.isNullOrBlank()) {
            InlineNoticeBanner(
                message = state.generateError,
                tone = if (state.isIndeterminateTimeout) NoticeTone.WARNING else NoticeTone.ERROR,
                actionLabel = if (!state.isGenerating && isReady) "Thử lại" else null,
                onActionClick = { onGenerateSummary(summary != null) }
            )
            Spacer(modifier = Modifier.height(spacing.md))
        }

        when {
            state.isLoadingFromDb && summary == null -> {
                ShimmerListPlaceholder(itemCount = 3)
            }

            state.loadError != null && summary == null && !state.isGenerating -> {
                StateFeedbackView(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Không tải được bản tóm tắt",
                    description = state.loadError,
                    actionLabel = "Thử lại",
                    onActionClick = onRetryLoad,
                    isError = true
                )
            }

            summary != null -> {
                if (summary.stale) {
                    InlineNoticeBanner(
                        message = "Tài liệu đã được xử lý lại. Bản tóm tắt này thuộc phiên bản cũ.",
                        tone = NoticeTone.WARNING,
                        actionLabel = if (isReady && !state.isGenerating) "Cập nhật lại" else null,
                        onActionClick = { onGenerateSummary(true) }
                    )
                    Spacer(modifier = Modifier.height(spacing.md))
                }

                // Utility Action Row: Copy | Regenerate | Delete (DG05)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(summary.content))
                            onCopiedFeedback("Đã sao chép nội dung tóm tắt.")
                        },
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sao chép", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = { onGenerateSummary(true) },
                        enabled = isReady && !state.isGenerating,
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tạo lại", style = MaterialTheme.typography.labelMedium)
                    }

                    if (onSaveSummaryAsNote != null) {
                        OutlinedButton(
                            onClick = { onSaveSummaryAsNote(summary) },
                            enabled = !isSavingNote && !state.isGenerating,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NoteAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isSavingNote) "Đang lưu..." else "Lưu ghi chú",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = onRequestDeleteSummary,
                        enabled = !state.isGenerating,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Xóa tóm tắt",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Xóa",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.sm))

                // Markdown Content Surface
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(spacing.lg)) {
                        MarkdownReader(
                            markdown = summary.content,
                            onCodeCopied = { onCopiedFeedback("Đã sao chép đoạn mã.") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.md))

                Text(
                    text = "Mô hình: ${summary.modelName} • Phiên bản xử lý v${summary.processingVersion} • Cập nhật: ${formatSummaryTimestamp(summary.updatedAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Spacer(modifier = Modifier.height(spacing.xl))
            }

            !isReady && !state.isGenerating -> {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    StateFeedbackView(
                        icon = Icons.Rounded.HourglassTop,
                        title = "Tài liệu chưa sẵn sàng để tóm tắt",
                        description = "Tài liệu cần đạt trạng thái Sẵn sàng (READY) sau khi trích xuất và lập chỉ mục xong để tạo tóm tắt AI."
                    )
                }
            }

            !state.isGenerating -> {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    StateFeedbackView(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Chưa có bản tóm tắt \"${state.selectedType.label}\"",
                        description = state.selectedType.description,
                        actionLabel = "Tạo tóm tắt AI",
                        onActionClick = { onGenerateSummary(false) }
                    )
                }
            }
        }
    }
}

private fun formatSummaryTimestamp(isoUtc: String): String {
    // Convert "2026-12-01T09:30:00Z" into concise readable "01/12/2026 09:30 UTC" safely across API 24+
    val trimmed = isoUtc.trim()
    val datePart = trimmed.substringBefore('T', missingDelimiterValue = "")
    val timePart = trimmed.substringAfter('T', missingDelimiterValue = "").take(5)
    val dateSegments = datePart.split("-")
    return if (dateSegments.size == 3 && timePart.length == 5) {
        "${dateSegments[2]}/${dateSegments[1]}/${dateSegments[0]} $timePart"
    } else {
        trimmed
    }
}

@Preview(showBackground = true, name = "S06 Summary Content Stale - Light")
@Composable
private fun DocumentSummaryStaleLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            DocumentSummaryTab(
                documentStatus = DocumentStatus.READY,
                state = SummaryTabUiState(
                    selectedType = SummaryType.DETAILED,
                    cachedSummaries = mapOf(
                        SummaryType.DETAILED to DocumentSummary(
                            id = "sum-1",
                            documentId = "doc-1",
                            summaryType = SummaryType.DETAILED,
                            content = "## Nội dung cốt lõi\n\n- **Trừu tượng hóa** giúp giảm độ phức tạp hệ thống.\n- **Đóng gói** bảo vệ trạng thái nội bộ.",
                            modelName = "openai/gpt-4o-mini",
                            processingVersion = 1,
                            stale = true,
                            createdAt = "2026-12-01T09:00:00Z",
                            updatedAt = "2026-12-01T09:30:00Z"
                        )
                    ),
                    loadedTypes = setOf(SummaryType.DETAILED)
                ),
                onSelectSummaryType = {},
                onGenerateSummary = {},
                onRetryLoad = {},
                onRequestDeleteSummary = {},
                onCopiedFeedback = {}
            )
        }
    }
}

@Preview(showBackground = true, name = "S06 Summary Empty - Dark")
@Composable
private fun DocumentSummaryEmptyDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            DocumentSummaryTab(
                documentStatus = DocumentStatus.READY,
                state = SummaryTabUiState(
                    selectedType = SummaryType.KEY_POINTS,
                    loadedTypes = setOf(SummaryType.KEY_POINTS)
                ),
                onSelectSummaryType = {},
                onGenerateSummary = {},
                onRetryLoad = {},
                onRequestDeleteSummary = {},
                onCopiedFeedback = {}
            )
        }
    }
}
