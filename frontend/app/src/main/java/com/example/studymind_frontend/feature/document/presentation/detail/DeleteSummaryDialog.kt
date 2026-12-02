package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
import com.example.studymind_frontend.ui.theme.StudyMindTheme

enum class DeleteSummaryScope {
    CURRENT_TYPE_ONLY,
    ALL_TYPES
}

/**
 * DG05: Delete Document Summary Confirmation Dialog.
 * Allows deleting either the currently viewed SummaryType (?summaryType=) or all summaries for the document.
 */
@Composable
fun DeleteSummaryDialog(
    currentSummaryType: SummaryType,
    isDeleting: Boolean,
    onConfirm: (DeleteSummaryScope) -> Unit,
    onDismiss: () -> Unit
) {
    var scope by remember(currentSummaryType) { mutableStateOf(DeleteSummaryScope.CURRENT_TYPE_ONLY) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Xóa bản tóm tắt AI?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Chọn phạm vi xóa. Tệp PDF gốc và dữ liệu chỉ mục AI sẽ không bị ảnh hưởng.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(enabled = !isDeleting) { scope = DeleteSummaryScope.CURRENT_TYPE_ONLY }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = scope == DeleteSummaryScope.CURRENT_TYPE_ONLY,
                        onClick = { if (!isDeleting) scope = DeleteSummaryScope.CURRENT_TYPE_ONLY }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Chỉ xóa bản \"${currentSummaryType.label}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(enabled = !isDeleting) { scope = DeleteSummaryScope.ALL_TYPES }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = scope == DeleteSummaryScope.ALL_TYPES,
                        onClick = { if (!isDeleting) scope = DeleteSummaryScope.ALL_TYPES }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Xóa toàn bộ bản tóm tắt của tài liệu",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(scope) },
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
                    Text("Xóa tóm tắt")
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

@Preview(showBackground = true, name = "DG05 Delete Summary - Light")
@Composable
private fun DeleteSummaryDialogPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        DeleteSummaryDialog(
            currentSummaryType = SummaryType.DETAILED,
            isDeleting = false,
            onConfirm = {},
            onDismiss = {}
        )
    }
}
