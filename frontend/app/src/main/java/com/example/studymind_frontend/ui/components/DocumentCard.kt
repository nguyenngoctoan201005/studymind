package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import com.example.studymind_frontend.ui.theme.SubjectColorPalette

/**
 * Shared Component #5: Standard DocumentCard for S04 Library.
 */
@Composable
fun DocumentCard(
    document: DocumentItem,
    subjectName: String?,
    onCardClick: () -> Unit,
    onMoreClick: () -> Unit,
    onAskAiClick: () -> Unit,
    onRetryClick: () -> Unit,
    onProcessNowClick: () -> Unit,
    modifier: Modifier = Modifier,
    showProcessNowAction: Boolean = false,
    errorMessageHint: String? = null,
    isActionBusy: Boolean = false
) {
    val spacing = StudyMindThemeDefaults.spacing
    val isDark = StudyMindThemeDefaults.isDarkTheme
    val subjectColor = document.subjectId?.let { SubjectColorPalette.forSubjectId(it, isDark) }

    Surface(
        onClick = onCardClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.lg, top = spacing.md, end = spacing.xs, bottom = spacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = document.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Metadata row: Subject tag • pages (if present) • fileSize
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (subjectColor != null && !subjectName.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = subjectColor.container
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(subjectColor.accent)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = subjectName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = subjectColor.accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Chưa phân loại",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (document.totalPages != null && document.totalPages > 0) {
                            Text(
                                text = "• ${document.totalPages} trang",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = "• ${DocumentValidation.formatFileSize(document.fileSize)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = onMoreClick) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Tác vụ tài liệu",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DocumentStatusBadge(status = document.status)

                when (document.status) {
                    DocumentStatus.READY -> {
                        FilledTonalButton(
                            onClick = onAskAiClick,
                            enabled = !isActionBusy,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Hỏi AI",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    DocumentStatus.FAILED -> {
                        OutlinedButton(
                            onClick = onRetryClick,
                            enabled = !isActionBusy,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Thử lại",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    DocumentStatus.UPLOADED -> {
                        if (showProcessNowAction) {
                            OutlinedButton(
                                onClick = onProcessNowClick,
                                enabled = !isActionBusy,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Xử lý ngay",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        } else {
                            Text(
                                text = "Đang đưa vào hàng đợi...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    DocumentStatus.PROCESSING -> {
                        Text(
                            text = "Đang trích xuất & lập chỉ mục...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (document.status == DocumentStatus.FAILED) {
                Spacer(modifier = Modifier.height(6.dp))
                val guidanceText = when {
                    DocumentValidation.isLikelyUnrecoverablePdfError(errorMessageHint) ->
                        "Hãy tải lên bản PDF có thể bôi đen chữ (chưa hỗ trợ PDF scan/mã hóa)."
                    !errorMessageHint.isNullOrBlank() ->
                        errorMessageHint
                    else ->
                        "Chạm để xem chi tiết lỗi"
                }
                Text(
                    text = guidanceText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = spacing.md)
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "DocumentCards - Light")
@Composable
private fun DocumentCardLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DocumentCard(
                    document = sampleDoc(DocumentStatus.READY),
                    subjectName = "Cấu trúc dữ liệu",
                    onCardClick = {},
                    onMoreClick = {},
                    onAskAiClick = {},
                    onRetryClick = {},
                    onProcessNowClick = {}
                )
                DocumentCard(
                    document = sampleDoc(DocumentStatus.FAILED).copy(
                        title = "Bài giảng Chương 4 — Bản scan không có text",
                        subjectId = null
                    ),
                    subjectName = null,
                    errorMessageHint = "PDF contains no extractable text; scanned or image-only PDFs are not supported",
                    onCardClick = {},
                    onMoreClick = {},
                    onAskAiClick = {},
                    onRetryClick = {},
                    onProcessNowClick = {}
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "DocumentCards - Dark")
@Composable
private fun DocumentCardDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DocumentCard(
                    document = sampleDoc(DocumentStatus.PROCESSING),
                    subjectName = "Hệ điều hành",
                    onCardClick = {},
                    onMoreClick = {},
                    onAskAiClick = {},
                    onRetryClick = {},
                    onProcessNowClick = {}
                )
                DocumentCard(
                    document = sampleDoc(DocumentStatus.UPLOADED),
                    subjectName = "Hệ điều hành",
                    showProcessNowAction = true,
                    onCardClick = {},
                    onMoreClick = {},
                    onAskAiClick = {},
                    onRetryClick = {},
                    onProcessNowClick = {}
                )
            }
        }
    }
}

private fun sampleDoc(status: DocumentStatus) = DocumentItem(
    id = "doc-sample-1",
    title = "Giáo trình Lập trình Hướng đối tượng (Chương 1–6)",
    fileName = "oop-chuong-1-6.pdf",
    fileSize = 2_450_000L,
    contentType = "application/pdf",
    totalPages = 84,
    totalChunks = 112,
    processingVersion = 1,
    status = status,
    subjectId = "subject-1",
    processedAt = null,
    createdAt = "2026-12-01T10:00:00Z",
    updatedAt = "2026-12-01T10:00:00Z"
)
