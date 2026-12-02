package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Shared Component #4: 4-state semantic badge matching Backend DocumentStatus.
 */
@Composable
fun DocumentStatusBadge(
    status: DocumentStatus,
    modifier: Modifier = Modifier
) {
    val semantic = StudyMindThemeDefaults.semanticColors

    val (label, contentColor, containerColor) = when (status) {
        DocumentStatus.READY -> Triple("Sẵn sàng", semantic.ready, semantic.readyContainer)
        DocumentStatus.PROCESSING -> Triple("Đang xử lý", semantic.processing, semantic.processingContainer)
        DocumentStatus.UPLOADED -> Triple("Chờ xử lý", semantic.uploaded, semantic.uploadedContainer)
        DocumentStatus.FAILED -> Triple("Xử lý thất bại", semantic.failed, semantic.failedContainer)
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (status) {
                DocumentStatus.PROCESSING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.8.dp,
                        color = contentColor
                    )
                }
                DocumentStatus.READY -> {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
                DocumentStatus.UPLOADED -> {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
                DocumentStatus.FAILED -> {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(5.dp))

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor
            )
        }
    }
}

@Preview(showBackground = true, name = "DocumentStatusBadge - Light")
@Composable
private fun DocumentStatusBadgeLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocumentStatusBadge(DocumentStatus.READY)
                DocumentStatusBadge(DocumentStatus.PROCESSING)
                DocumentStatusBadge(DocumentStatus.UPLOADED)
                DocumentStatusBadge(DocumentStatus.FAILED)
            }
        }
    }
}

@Preview(showBackground = true, name = "DocumentStatusBadge - Dark")
@Composable
private fun DocumentStatusBadgeDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocumentStatusBadge(DocumentStatus.READY)
                DocumentStatusBadge(DocumentStatus.PROCESSING)
                DocumentStatusBadge(DocumentStatus.UPLOADED)
                DocumentStatusBadge(DocumentStatus.FAILED)
            }
        }
    }
}
