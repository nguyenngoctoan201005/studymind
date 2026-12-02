package com.example.studymind_frontend.feature.document.presentation.components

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
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.feature.document.presentation.library.RenameDialogState
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * DG01: Rename Document Dialog (PATCH /api/v1/documents/{id}).
 */
@Composable
fun RenameDocumentDialog(
    state: RenameDialogState,
    onTitleChange: (String) -> Unit,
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
                text = "Đổi tên tài liệu",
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
                    value = state.title,
                    onValueChange = onTitleChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSubmitting,
                    label = { Text("Tiêu đề tài liệu") },
                    singleLine = false,
                    maxLines = 3,
                    isError = state.titleError != null,
                    supportingText = {
                        val text = state.titleError
                            ?: "${state.title.trim().length}/${DocumentValidation.MAX_TITLE_LENGTH}"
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
                    Text("Lưu")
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
 * DG02: Delete Document Confirmation Dialog (DELETE /api/v1/documents/{id}).
 */
@Composable
fun DeleteDocumentDialog(
    document: DocumentItem,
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
                text = "Xóa tài liệu vĩnh viễn?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column {
                Text(
                    text = "Bạn muốn xóa tài liệu \"${document.title}\"?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tệp PDF, bản tóm tắt và chỉ mục AI của tài liệu sẽ bị xóa vĩnh viễn. Lịch sử hội thoại và các đoạn trích dẫn trước đó vẫn được giữ lại.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isDeleting && document.status != DocumentStatus.PROCESSING,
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
                    Text("Xóa tài liệu")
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

@Preview(showBackground = true, name = "DG01 Rename Document - Light")
@Composable
private fun RenameDocumentDialogPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        RenameDocumentDialog(
            state = RenameDialogState(
                documentId = "doc-1",
                title = "Giáo trình Giải tích 1"
            ),
            onTitleChange = {},
            onConfirm = {},
            onDismiss = {}
        )
    }
}
