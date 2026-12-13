package com.example.studymind_frontend.feature.document.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentSortOption
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.feature.document.presentation.library.UploadSheetState
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.ui.components.DocumentStatusBadge
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.components.SubjectFilterChip
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import com.example.studymind_frontend.ui.theme.SubjectColorPalette
import kotlin.math.roundToInt

/**
 * BS01: Upload PDF Modal Bottom Sheet (SAF picker + local validation + real upload progress + optional subject).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadPdfBottomSheet(
    state: UploadSheetState,
    subjects: List<Subject>,
    onPickFileClick: () -> Unit,
    onTitleChange: (String) -> Unit,
    onSubjectSelected: (String?) -> Unit,
    onConfirmUpload: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.xl)
                .padding(bottom = spacing.xl)
        ) {
            Text(
                text = "Tải lên tài liệu học tập",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Hỗ trợ tệp PDF (.pdf), PowerPoint (.pptx) và Word (.docx), tối đa 20 MB.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(spacing.lg))

            if (!state.bannerError.isNullOrBlank()) {
                InlineNoticeBanner(
                    message = state.bannerError,
                    tone = NoticeTone.ERROR
                )
                Spacer(modifier = Modifier.height(spacing.md))
            }

            // SAF File Picker Card
            Surface(
                onClick = { if (!state.isUploading) onPickFileClick() },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.fileError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.selectedFile != null) {
                                    Icons.Rounded.Description
                                } else {
                                    Icons.Rounded.UploadFile
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(spacing.md))

                    Column(modifier = Modifier.weight(1f)) {
                        val file = state.selectedFile
                        if (file != null) {
                            Text(
                                text = file.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${DocumentValidation.formatFileSize(file.sizeBytes)} • Chạm để đổi tệp",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "Chọn tài liệu từ thiết bị",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Hỗ trợ .pdf, .pptx, .docx (tối đa 20 MB)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (!state.fileError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.fileError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(spacing.lg))

            OutlinedTextField(
                value = state.title,
                onValueChange = onTitleChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isUploading,
                label = { Text("Tiêu đề tài liệu (tùy chọn)") },
                placeholder = { Text("Tự động gợi ý từ tên tệp đã chọn") },
                singleLine = true,
                isError = state.titleError != null,
                supportingText = {
                    val text = state.titleError
                        ?: "${state.title.trim().length}/${DocumentValidation.MAX_TITLE_LENGTH}"
                    Text(text = text)
                },
                shape = MaterialTheme.shapes.medium
            )

            Spacer(modifier = Modifier.height(spacing.md))

            Text(
                text = "Gán môn học (tùy chọn)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(spacing.sm))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                item(key = "upload_subject_none") {
                    SubjectFilterChip(
                        label = "Chưa phân loại",
                        selected = state.selectedSubjectId == null,
                        onClick = { if (!state.isUploading) onSubjectSelected(null) }
                    )
                }
                items(items = subjects, key = { "upload_sub_${it.id}" }) { subject ->
                    SubjectFilterChip(
                        label = subject.name,
                        subjectId = subject.id,
                        selected = state.selectedSubjectId == subject.id,
                        onClick = { if (!state.isUploading) onSubjectSelected(subject.id) }
                    )
                }
            }

            if (state.isUploading) {
                Spacer(modifier = Modifier.height(spacing.lg))
                val percent = (state.uploadProgress * 100f).roundToInt().coerceIn(0, 100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (percent >= 100) "Đang lưu và phân loại tài liệu..." else "Đang tải lên máy chủ...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.uploadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(spacing.xl))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !state.isUploading,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Hủy")
                }
                Button(
                    onClick = onConfirmUpload,
                    enabled = !state.isUploading && state.selectedFile != null,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                ) {
                    if (state.isUploading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Tải lên")
                    }
                }
            }
        }
    }
}

/**
 * BS02: Filter by DocumentStatus & Sort Bottom Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentFilterSortBottomSheet(
    currentStatus: DocumentStatus?,
    currentSort: DocumentSortOption,
    onApply: (DocumentStatus?, DocumentSortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    var selectedStatus by remember(currentStatus) { mutableStateOf(currentStatus) }
    var selectedSort by remember(currentSort) { mutableStateOf(currentSort) }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.xl)
                .padding(bottom = spacing.xl)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lọc & Sắp xếp tài liệu",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = {
                        selectedStatus = null
                        selectedSort = DocumentSortOption.CREATED_DESC
                    }
                ) {
                    Text("Đặt lại")
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            Text(
                text = "Trạng thái xử lý",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(spacing.sm))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs)
            ) {
                val options: List<Pair<DocumentStatus?, String>> = listOf(
                    null to "Tất cả",
                    DocumentStatus.READY to "Sẵn sàng",
                    DocumentStatus.PROCESSING to "Đang xử lý",
                    DocumentStatus.UPLOADED to "Chờ xử lý",
                    DocumentStatus.FAILED to "Thất bại"
                )
                options.forEach { (status, label) ->
                    FilterChip(
                        selected = selectedStatus == status,
                        onClick = { selectedStatus = status },
                        label = { Text(label) },
                        shape = MaterialTheme.shapes.small
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(spacing.lg))

            Text(
                text = "Sắp xếp theo",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(spacing.xs))

            DocumentSortOption.entries.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { selectedSort = option }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedSort == option,
                        onClick = { selectedSort = option }
                    )
                    Spacer(modifier = Modifier.width(spacing.sm))
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))

            Button(
                onClick = { onApply(selectedStatus, selectedSort) },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Áp dụng")
            }
        }
    }
}

/**
 * BS03: Document Quick Actions Bottom Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentActionsBottomSheet(
    document: DocumentItem,
    subjectName: String?,
    onRenameClick: () -> Unit,
    onAssignSubjectClick: () -> Unit,
    onAskAiClick: () -> Unit,
    onCreateQuizClick: () -> Unit = {},
    onCreateFlashcardsClick: () -> Unit = {},
    onProcessNowClick: () -> Unit,
    onRetryClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    val isProcessing = document.status == DocumentStatus.PROCESSING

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
                .padding(bottom = spacing.lg)
        ) {
            Column(modifier = Modifier.padding(horizontal = spacing.xl)) {
                Text(
                    text = document.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    DocumentStatusBadge(status = document.status)
                    Text(
                        text = subjectName ?: "Chưa phân loại",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(spacing.xs))

            SheetActionItem(
                icon = Icons.Rounded.DriveFileRenameOutline,
                label = "Đổi tên tài liệu",
                onClick = onRenameClick
            )
            SheetActionItem(
                icon = Icons.Rounded.Folder,
                label = "Gán / Đổi môn học",
                subtitle = subjectName ?: "Hiện đang Chưa phân loại",
                onClick = onAssignSubjectClick
            )
            SheetActionItem(
                icon = Icons.Rounded.AutoAwesome,
                label = "Hỏi AI về tài liệu này",
                subtitle = if (document.status == DocumentStatus.READY) {
                    "Mở hội thoại hỏi đáp RAG"
                } else {
                    "Tài liệu cần đạt trạng thái Sẵn sàng"
                },
                enabled = document.status == DocumentStatus.READY,
                onClick = onAskAiClick
            )
            SheetActionItem(
                icon = Icons.Rounded.Quiz,
                label = "Tạo bài Quiz AI",
                subtitle = if (document.status == DocumentStatus.READY) {
                    "Sinh đề trắc nghiệm kèm trích dẫn trang nguồn"
                } else {
                    "Tài liệu cần đạt trạng thái Sẵn sàng"
                },
                enabled = document.status == DocumentStatus.READY,
                onClick = onCreateQuizClick
            )
            SheetActionItem(
                icon = Icons.Rounded.Style,
                label = "Tạo bộ Flashcards AI",
                subtitle = if (document.status == DocumentStatus.READY) {
                    "Tạo thẻ ghi nhớ ôn tập lặp lại ngắt quãng SM-2"
                } else {
                    "Tài liệu cần đạt trạng thái Sẵn sàng"
                },
                enabled = document.status == DocumentStatus.READY,
                onClick = onCreateFlashcardsClick
            )

            if (document.status == DocumentStatus.UPLOADED) {
                SheetActionItem(
                    icon = Icons.Rounded.PlayArrow,
                    label = "Xử lý ngay",
                    subtitle = "Kích hoạt trích xuất và lập chỉ mục AI",
                    onClick = onProcessNowClick
                )
            }

            if (document.status == DocumentStatus.FAILED) {
                SheetActionItem(
                    icon = Icons.Rounded.Refresh,
                    label = "Thử lại xử lý",
                    subtitle = "Chạy lại pipeline lập chỉ mục",
                    onClick = onRetryClick
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = spacing.xs)
            )

            SheetActionItem(
                icon = Icons.Rounded.DeleteOutline,
                label = "Xóa tài liệu",
                subtitle = if (isProcessing) "Không thể xóa trong khi hệ thống đang xử lý" else null,
                enabled = !isProcessing,
                destructive = true,
                onClick = onDeleteClick
            )
        }
    }
}

/**
 * Compact Practice Picker Bottom Sheet opened from the "Ôn tập" button on DocumentCard or DocumentDetail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentPracticePickerBottomSheet(
    documentTitle: String,
    onCreateQuizClick: () -> Unit,
    onCreateFlashcardsClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing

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
            Text(
                text = "Ôn tập tài liệu",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = documentTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(spacing.lg))

            Surface(
                onClick = onCreateQuizClick,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Quiz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(spacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tạo bài Quiz AI",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Trắc nghiệm & Đúng/Sai kèm giải thích và trích dẫn trang nguồn",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))

            Surface(
                onClick = onCreateFlashcardsClick,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Style,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(spacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tạo bộ Flashcards AI",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Thẻ ghi nhớ lật 3D tự lên lịch lặp lại ngắt quãng SM-2",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    val spacing = StudyMindThemeDefaults.spacing
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = spacing.xl, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(spacing.lg))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * BS04: Assign / Change Subject Modal Bottom Sheet (PATCH /api/v1/documents/{id}/subject).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignSubjectBottomSheet(
    document: DocumentItem,
    subjects: List<Subject>,
    isAssigning: Boolean,
    onSelectSubject: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    val isDark = StudyMindThemeDefaults.isDarkTheme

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
                .padding(bottom = spacing.lg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.xl),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gán môn học",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = document.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isAssigning) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                item(key = "assign_uncategorized") {
                    val selected = document.subjectId == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isAssigning) { onSelectSubject(null) }
                            .padding(horizontal = spacing.xl, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(spacing.md))
                        Text(
                            text = "Chưa phân loại",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Đang chọn",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                items(items = subjects, key = { "assign_sub_${it.id}" }) { subject ->
                    val selected = document.subjectId == subject.id
                    val accent = SubjectColorPalette.forSubjectId(subject.id, isDark).accent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isAssigning) { onSelectSubject(subject.id) }
                            .padding(horizontal = spacing.xl, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(modifier = Modifier.width(spacing.md))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${subject.documentCount} tài liệu",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Đang chọn",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
