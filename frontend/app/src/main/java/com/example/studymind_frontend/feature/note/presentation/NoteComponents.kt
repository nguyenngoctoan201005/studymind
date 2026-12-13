package com.example.studymind_frontend.feature.note.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.ui.components.MarkdownReader
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

data class NoteTagColors(
    val container: Color,
    val accent: Color
)

@Composable
fun noteTagColors(tag: NoteColorTag): NoteTagColors {
    val isDark = StudyMindThemeDefaults.isDarkTheme
    return when (tag) {
        NoteColorTag.DEFAULT -> NoteTagColors(
            container = MaterialTheme.colorScheme.surface,
            accent = MaterialTheme.colorScheme.outline
        )
        NoteColorTag.BLUE -> if (isDark) {
            NoteTagColors(Color(0xFF17253B), Color(0xFF60A5FA))
        } else {
            NoteTagColors(Color(0xFFEFF6FF), Color(0xFF2563EB))
        }
        NoteColorTag.GREEN -> if (isDark) {
            NoteTagColors(Color(0xFF122C24), Color(0xFF34D399))
        } else {
            NoteTagColors(Color(0xFFECFDF5), Color(0xFF059669))
        }
        NoteColorTag.AMBER -> if (isDark) {
            NoteTagColors(Color(0xFF2E2212), Color(0xFFFBBF24))
        } else {
            NoteTagColors(Color(0xFFFFFBEB), Color(0xFFD97706))
        }
        NoteColorTag.PURPLE -> if (isDark) {
            NoteTagColors(Color(0xFF251A36), Color(0xFFA78BFA))
        } else {
            NoteTagColors(Color(0xFFF5F3FF), Color(0xFF7C3AED))
        }
        NoteColorTag.ROSE -> if (isDark) {
            NoteTagColors(Color(0xFF331823), Color(0xFFFB7185))
        } else {
            NoteTagColors(Color(0xFFFFF1F2), Color(0xFFE11D48))
        }
    }
}

@Composable
fun StudyNoteCard(
    note: StudyNote,
    onEditClick: () -> Unit,
    onTogglePinClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onSourceClick: ((documentId: String, pageNumber: Int?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val tagColors = noteTagColors(note.colorTag)
    var expanded by remember(note.id) { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = MaterialTheme.shapes.large,
        color = tagColors.container,
        border = BorderStroke(
            width = 1.dp,
            color = if (note.colorTag == NoteColorTag.DEFAULT) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                tagColors.accent.copy(alpha = 0.35f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(tagColors.accent)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (note.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Đã ghim",
                                tint = tagColors.accent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = note.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Metadata chips: Subject, Document + Page
                    val hasMeta = !note.subjectName.isNullOrBlank() ||
                        !note.documentTitle.isNullOrBlank() ||
                        note.pageNumber != null
                    if (hasMeta) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!note.subjectName.isNullOrBlank()) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = note.subjectName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (!note.documentId.isNullOrBlank() && (!note.documentTitle.isNullOrBlank() || note.pageNumber != null)) {
                                val docLabel = buildString {
                                    if (!note.documentTitle.isNullOrBlank()) {
                                        append(note.documentTitle.take(26))
                                        if (note.documentTitle.length > 26) append("…")
                                    }
                                    if (note.pageNumber != null) {
                                        if (isNotEmpty()) append(" • ")
                                        append("Tr. ${note.pageNumber}")
                                    }
                                }
                                Surface(
                                    onClick = { onSourceClick?.invoke(note.documentId, note.pageNumber) },
                                    enabled = onSourceClick != null,
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = docLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            } else if (note.pageNumber != null) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        text = "Trang ${note.pageNumber}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.sm))

            if (expanded) {
                MarkdownReader(
                    markdown = note.content,
                    onCodeCopied = {}
                )
            } else {
                Text(
                    text = note.content.replace("\n", " ").trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) "Thu gọn" else "Xem đầy đủ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onTogglePinClick, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = if (note.isPinned) "Bỏ ghim" else "Ghim ghi chú",
                        tint = if (note.isPinned) tagColors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onEditClick, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Chỉnh sửa",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onDeleteClick, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Xóa ghi chú",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorBottomSheet(
    sheetTitle: String,
    initialTitle: String = "",
    initialContent: String = "",
    initialPageNumber: Int? = null,
    initialColorTag: NoteColorTag = NoteColorTag.DEFAULT,
    initialPinned: Boolean = false,
    showPageNumberField: Boolean = true,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String, pageNumber: Int?, colorTag: NoteColorTag, isPinned: Boolean) -> Unit
) {
    val spacing = StudyMindThemeDefaults.spacing
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var content by remember(initialContent) { mutableStateOf(initialContent) }
    var pageText by remember(initialPageNumber) { mutableStateOf(initialPageNumber?.toString().orEmpty()) }
    var selectedColor by remember(initialColorTag) { mutableStateOf(initialColorTag) }
    var isPinned by remember(initialPinned) { mutableStateOf(initialPinned) }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenPadding)
                .padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Text(
                text = sheetTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 200) title = it },
                label = { Text("Tiêu đề ghi chú") },
                placeholder = { Text("VD: 4 điều kiện Coffman gây Deadlock") },
                singleLine = true,
                enabled = !isSaving,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Nội dung (hỗ trợ Markdown)") },
                placeholder = { Text("Ghi chú ý chính, công thức hoặc nhận xét của bạn...") },
                minLines = 4,
                maxLines = 10,
                enabled = !isSaving,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )

            if (showPageNumberField) {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { raw -> pageText = raw.filter { it.isDigit() }.take(5) },
                    label = { Text("Số trang tham chiếu (không bắt buộc)") },
                    singleLine = true,
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Nhãn màu",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NoteColorTag.entries.forEach { tag ->
                        val colors = noteTagColors(tag)
                        FilterChip(
                            selected = selectedColor == tag,
                            onClick = { selectedColor = tag },
                            enabled = !isSaving,
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent)
                                )
                            },
                            label = { Text(tag.label) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Ghim ghi chú lên đầu danh sách",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Switch(
                    checked = isPinned,
                    onCheckedChange = { isPinned = it },
                    enabled = !isSaving
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving
                ) {
                    Text("Hủy")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val parsedPage = pageText.trim().toIntOrNull()?.takeIf { it >= 1 }
                        onSave(title.trim(), content.trim(), parsedPage, selectedColor, isPinned)
                    },
                    enabled = !isSaving && title.isNotBlank() && content.isNotBlank(),
                    shape = MaterialTheme.shapes.medium
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Lưu ghi chú")
                }
            }
        }
    }
}

@Composable
fun BookmarkLabelDialog(
    pageNumber: Int,
    initialLabel: String?,
    isExisting: Boolean = false,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (label: String?) -> Unit,
    onRemove: (() -> Unit)? = null
) {
    var label by remember(pageNumber, initialLabel) { mutableStateOf(initialLabel.orEmpty()) }
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (isExisting) "Đánh dấu Trang $pageNumber" else "Đánh dấu Trang $pageNumber",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { if (it.length <= 120) label = it },
                    label = { Text("Tiêu đề / nhãn ghi nhớ (tùy chọn)") },
                    placeholder = { Text("VD: Định lý quan trọng, công thức thi...") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isExisting && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        enabled = !isSaving,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkRemove,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Bỏ đánh dấu trang này",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(label.trim().ifEmpty { null }) },
                enabled = !isSaving,
                shape = MaterialTheme.shapes.medium
            ) {
                Text(if (isExisting) "Cập nhật" else "Lưu đánh dấu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Hủy")
            }
        }
    )
}
