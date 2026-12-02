package com.example.studymind_frontend.feature.chat.presentation.components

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
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

data class RenameConversationDialogState(
    val conversationId: String,
    val title: String,
    val titleError: String? = null,
    val bannerError: String? = null,
    val isSubmitting: Boolean = false
)

/**
 * DG06: Rename Conversation Dialog (PATCH /api/v1/conversations/{id}).
 */
@Composable
fun RenameConversationDialog(
    state: RenameConversationDialogState,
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
                text = "Đổi tên hội thoại",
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
                    label = { Text("Tên hội thoại") },
                    maxLines = 3,
                    isError = state.titleError != null,
                    supportingText = {
                        val text = state.titleError
                            ?: "${state.title.trim().length}/${ChatValidation.MAX_TITLE_LENGTH}"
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
            TextButton(onClick = onDismiss, enabled = !state.isSubmitting) {
                Text("Hủy")
            }
        }
    )
}

/**
 * DG07: Delete Conversation Confirmation Dialog (DELETE /api/v1/conversations/{id}).
 */
@Composable
fun DeleteConversationDialog(
    conversationTitle: String,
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
                text = "Xóa cuộc hội thoại?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column {
                Text(
                    text = "Bạn muốn xóa hội thoại \"$conversationTitle\"?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Toàn bộ tin nhắn và nguồn trích dẫn trong hội thoại này sẽ bị xóa vĩnh viễn. Các tệp PDF gốc sẽ không bị ảnh hưởng.",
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
                    Text("Xóa hội thoại")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isDeleting) {
                Text("Hủy")
            }
        }
    )
}

@Preview(showBackground = true, name = "DG06 Rename Conversation - Light")
@Composable
private fun RenameConversationDialogPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        RenameConversationDialog(
            state = RenameConversationDialogState("c1", "Ôn tập Cấu trúc dữ liệu"),
            onTitleChange = {},
            onConfirm = {},
            onDismiss = {}
        )
    }
}
