package com.example.studymind_frontend.feature.subject.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

/**
 * DG03: Create / Edit Subject Dialog.
 */
@Composable
fun SubjectEditorDialog(
    state: SubjectEditorDialogState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing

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
            Column(modifier = Modifier.fillMaxWidth()) {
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

                Spacer(modifier = Modifier.height(spacing.md))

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
                    maxLines = 4,
                    isError = state.descriptionError != null,
                    supportingText = {
                        val text = state.descriptionError
                            ?: "${state.description.trim().length}/${SubjectValidation.MAX_DESCRIPTION_LENGTH}"
                        Text(text = text)
                    },
                    shape = MaterialTheme.shapes.medium
                )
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
                nameError = "Tên môn học này đã tồn tại."
            ),
            onNameChange = {},
            onDescriptionChange = {},
            onConfirm = {},
            onDismiss = {}
        )
    }
}
