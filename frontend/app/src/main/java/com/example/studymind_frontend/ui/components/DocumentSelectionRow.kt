package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Shared Component #11: Multi-document picker row for BS05 & BS06.
 * Automatically dims and disables documents whose status != READY or when the 10-document cap is reached.
 */
@Composable
fun DocumentSelectionRow(
    document: DocumentItem,
    subjectName: String?,
    selected: Boolean,
    selectionLimitReached: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val isReady = document.status == DocumentStatus.READY
    val isInteractive = isReady && (selected || !selectionLimitReached)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isReady) 1f else 0.55f),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = isInteractive, onClick = onToggle)
                .padding(horizontal = spacing.sm, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { if (isInteractive) onToggle() },
                enabled = isInteractive
            )

            Spacer(modifier = Modifier.width(4.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DocumentStatusBadge(status = document.status)
                    val meta = buildList {
                        if (!subjectName.isNullOrBlank()) add(subjectName)
                        if (document.totalPages != null && document.totalPages > 0) add("${document.totalPages} trang")
                    }.joinToString(" • ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "DocumentSelectionRow - Dark")
@Composable
private fun DocumentSelectionRowPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocumentSelectionRow(
                    document = DocumentItem(
                        "d1", "Giáo trình OOP", "oop.pdf", 1200000, "application/pdf",
                        60, 80, 1, DocumentStatus.READY, "s1", null, "", ""
                    ),
                    subjectName = "Lập trình OOP",
                    selected = true,
                    selectionLimitReached = false,
                    onToggle = {}
                )
                DocumentSelectionRow(
                    document = DocumentItem(
                        "d2", "Slide đang xử lý", "s.pdf", 500000, "application/pdf",
                        null, 0, 1, DocumentStatus.PROCESSING, null, null, "", ""
                    ),
                    subjectName = null,
                    selected = false,
                    selectionLimitReached = false,
                    onToggle = {}
                )
            }
        }
    }
}
