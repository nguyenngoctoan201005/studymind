package com.example.studymind_frontend.feature.subject.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.validation.SubjectValidation
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val WEEKLY_TARGET_PRESETS = listOf(60, 120, 180, 300)

/**
 * DG03: Create / Edit Subject Dialog with optional Exam Date & Weekly Target Minutes.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubjectEditorDialog(
    state: SubjectEditorDialogState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onExamDateChange: (String?) -> Unit = {},
    onTargetWeeklyMinutesChange: (Int) -> Unit = {},
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    var showDatePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (state.isEditMode) "Sửa môn học" else "Tạo môn học mới",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (!state.bannerError.isNullOrBlank()) {
                    InlineNoticeBanner(
                        message = state.bannerError,
                        tone = NoticeTone.ERROR
                    )
                    Spacer(modifier = Modifier.height(spacing.md))
                }

                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSubmitting,
                    label = { Text("Tên môn học") },
                    placeholder = { Text("VD: Cấu trúc dữ liệu & Giải thuật") },
                    singleLine = true,
                    isError = state.nameError != null,
                    supportingText = {
                        val text = state.nameError ?: "${state.name.trim().length}/${SubjectValidation.MAX_NAME_LENGTH}"
                        Text(text = text)
                    },
                    shape = MaterialTheme.shapes.medium
                )

                Spacer(modifier = Modifier.height(spacing.sm))

                OutlinedTextField(
                    value = state.description,
                    onValueChange = onDescriptionChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSubmitting,
                    label = { Text("Mô tả (tùy chọn)") },
                    placeholder = {
                        Text(
                            if (state.isEditMode) "Để trống để xóa mô tả hiện tại" else "Ghi chú ngắn về học phần..."
                        )
                    },
                    minLines = 2,
                    maxLines = 3,
                    isError = state.descriptionError != null,
                    supportingText = {
                        val text = state.descriptionError
                            ?: "${state.description.trim().length}/${SubjectValidation.MAX_DESCRIPTION_LENGTH}"
                        Text(text = text)
                    },
                    shape = MaterialTheme.shapes.medium
                )

                Spacer(modifier = Modifier.height(spacing.sm))

                Text(
                    text = "Ngày thi dự kiến (tùy chọn)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    onClick = { if (!state.isSubmitting) showDatePicker = true },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.examDate?.let { formatIsoDateForDisplay(it) }
                                ?: "Chưa đặt ngày thi",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.examDate != null) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (state.examDate != null && !state.isSubmitting) {
                            IconButton(
                                onClick = { onExamDateChange(null) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Xóa ngày thi",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.md))

                Text(
                    text = "Mục tiêu học mỗi tuần",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WEEKLY_TARGET_PRESETS.forEach { minutes ->
                        val label = if (minutes % 60 == 0) "${minutes / 60} giờ" else "$minutes phút"
                        FilterChip(
                            selected = state.targetWeeklyMinutes == minutes,
                            onClick = { onTargetWeeklyMinutesChange(minutes) },
                            enabled = !state.isSubmitting,
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting,
                shape = MaterialTheme.shapes.medium
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(if (state.isEditMode) "Lưu thay đổi" else "Tạo môn học")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting
            ) {
                Text("Hủy")
            }
        }
    )

    if (showDatePicker) {
        val initialMillis = remember(state.examDate) { parseIsoDateToUtcMillis(state.examDate) }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onExamDateChange(formatUtcMillisToIsoDate(millis))
                        }
                        showDatePicker = false
                    }
                ) { Text("Chọn") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Hủy") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

internal fun formatIsoDateForDisplay(isoDate: String): String {
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val parsed = parser.parse(isoDate) ?: return isoDate
        formatter.format(parsed)
    }.getOrDefault(isoDate)
}

internal fun parseIsoDateToUtcMillis(isoDate: String?): Long? {
    if (isoDate.isNullOrBlank()) return null
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        parser.parse(isoDate)?.time
    }.getOrNull()
}

internal fun formatUtcMillisToIsoDate(millis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return formatter.format(Date(millis))
}

/**
 * DG04: Delete Subject Confirmation Dialog.
 * Explicitly reassures user that documents are NOT deleted (ON DELETE SET NULL).
 */
@Composable
fun DeleteSubjectDialog(
    subject: Subject,
    isDeleting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Xóa môn học?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column {
                Text(
                    text = "Bạn muốn xóa môn học \"${subject.name}\"?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tài liệu trong môn này sẽ KHÔNG bị xóa mà được chuyển sang mục Chưa phân loại.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isDeleting,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                if (isDeleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError
                    )
                } else {
                    Text("Xóa môn học")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting
            ) {
                Text("Hủy")
            }
        }
    )
}

@Preview(showBackground = true, name = "DG03 Subject Editor - Light")
@Composable
private fun SubjectEditorDialogPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        SubjectEditorDialog(
            state = SubjectEditorDialogState(
                name = "Giải tích 1",
                examDate = "2026-12-25",
                targetWeeklyMinutes = 180,
                nameError = "Tên môn học này đã tồn tại."
            ),
            onNameChange = {},
            onDescriptionChange = {},
            onConfirm = {},
            onDismiss = {}
        )
    }
}
