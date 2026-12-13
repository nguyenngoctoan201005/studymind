package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import com.example.studymind_frontend.ui.theme.SubjectColorPalette

/**
 * Shared Component #5: Standard DocumentCard for S04 Library.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentCard(
    document: DocumentItem,
    subjectName: String?,
    onCardClick: () -> Unit,
    onMoreClick: () -> Unit,
    onAskAiClick: () -> Unit,
    onPracticeClick: (() -> Unit)? = null,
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

                    // Uniform Metadata row across PDF, DOCX, and PPTX: Format pill • Subject tag • pages/slides • fileSize
                    FlowRow(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        val (formatBg, formatFg) = formatBadgeColors(document.sourceFormat, isDark)
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = formatBg
                        ) {
                            Text(
                                text = document.sourceFormat.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = formatFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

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
                            val unit = if (document.sourceFormat == DocumentSourceFormat.PPTX) "slide" else "trang"
                            Text(
                                text = "• ${document.totalPages} $unit",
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

            if (document.readingProgressPercent > 0) {
                Spacer(modifier = Modifier.height(spacing.sm))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = spacing.md),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val unitLabel = if (document.sourceFormat == DocumentSourceFormat.PPTX) "slide" else "trang"
                        val pageDetail = if (document.lastReadPage != null && document.totalPages != null && document.totalPages > 0) {
                            "Đang đọc $unitLabel ${document.lastReadPage}/${document.totalPages}"
                        } else {
                            "Tiến độ đọc"
                        }
                        Text(
                            text = pageDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${document.readingProgressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (document.readingProgressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onPracticeClick != null) {
                                OutlinedButton(
                                    onClick = onPracticeClick,
                                    enabled = !isActionBusy,
                                    shape = MaterialTheme.shapes.small,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.School,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Ôn tập",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = onAskAiClick,
                                enabled = !isActionBusy,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Hỏi AI",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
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

private fun formatBadgeColors(
    format: DocumentSourceFormat,
    isDark: Boolean
): Pair<Color, Color> = when (format) {
    DocumentSourceFormat.PDF -> if (isDark) {
        Color(0xFF471A1A) to Color(0xFFFCA5A5)
    } else {
        Color(0xFFFDE8E8) to Color(0xFFB42318)
    }
    DocumentSourceFormat.DOCX -> if (isDark) {
        Color(0xFF172554) to Color(0xFF93C5FD)
    } else {
        Color(0xFFE6F0FF) to Color(0xFF1D4ED8)
    }
    DocumentSourceFormat.PPTX -> if (isDark) {
        Color(0xFF451A03) to Color(0xFFFCD34D)
    } else {
        Color(0xFFFEF3C7) to Color(0xFFB45309)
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
