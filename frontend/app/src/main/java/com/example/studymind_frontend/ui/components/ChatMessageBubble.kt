package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Shared Component #8: ChatMessageBubble for USER & ASSISTANT messages.
 * - USER: right-aligned `primaryContainer`.
 * - ASSISTANT: left-aligned `surfaceVariant`, MarkdownReader content, CitationChipStrip (or empty-source fallback hint),
 *   Copy button, and Regenerate button ONLY when [canRegenerate] is true (latest ASSISTANT message + READY docs).
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("DEPRECATION")
@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    canRegenerate: Boolean,
    isRegeneratingThisMessage: Boolean,
    onSourceClick: (MessageSource) -> Unit,
    onRegenerateClick: () -> Unit,
    onCopiedFeedback: (String) -> Unit,
    onCreateFlashcardClick: (() -> Unit)? = null,
    isCreatingFlashcard: Boolean = false,
    onSaveNoteClick: (() -> Unit)? = null,
    isSavingNote: Boolean = false,
    modifier: Modifier = Modifier
) {
    val spacing = StudyMindThemeDefaults.spacing
    val clipboard = LocalClipboardManager.current

    if (message.role == MessageRole.USER) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .alpha(if (message.isOptimistic) 0.85f else 1f),
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 6.dp,
                    bottomStart = 16.dp,
                    bottomEnd = 16.dp
                ),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.md)
                )
            }
        }
        return
    }

    // ASSISTANT (or SYSTEM) bubble
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .alpha(if (isRegeneratingThisMessage) 0.6f else 1f),
            shape = RoundedCornerShape(
                topStart = 6.dp,
                topEnd = 16.dp,
                bottomStart = 16.dp,
                bottomEnd = 16.dp
            ),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.md)) {
                if (isRegeneratingThisMessage) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = spacing.sm)
                    )
                }

                MarkdownReader(
                    markdown = message.content,
                    onCodeCopied = { onCopiedFeedback("Đã sao chép đoạn mã.") }
                )

                Spacer(modifier = Modifier.height(spacing.sm))

                if (message.sources.isNotEmpty()) {
                    CitationChipStrip(
                        sources = message.sources,
                        onSourceClick = onSourceClick
                    )
                } else {
                    Text(
                        text = "Không tìm thấy đoạn trích khớp trong tài liệu hiện tại — bạn có thể bổ sung thêm tài liệu vào hội thoại.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Action Row: Copy + Flashcard + Ghi chú + Regenerate (FlowRow prevents overflow on small screens)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(message.content))
                            onCopiedFeedback("Đã sao chép câu trả lời.")
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Sao chép",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sao chép", style = MaterialTheme.typography.labelMedium)
                    }

                    if (onCreateFlashcardClick != null && message.canCreateFlashcard && !isRegeneratingThisMessage) {
                        TextButton(
                            onClick = onCreateFlashcardClick,
                            enabled = !isCreatingFlashcard,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            if (isCreatingFlashcard) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Style,
                                    contentDescription = "Lưu Flashcard",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isCreatingFlashcard) "Đang tạo..." else "Flashcard",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    if (onSaveNoteClick != null && message.canSaveAsNote && !isRegeneratingThisMessage) {
                        TextButton(
                            onClick = onSaveNoteClick,
                            enabled = !isSavingNote,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            if (isSavingNote) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.NoteAdd,
                                    contentDescription = "Lưu ghi chú",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isSavingNote) "Đang lưu..." else "Ghi chú",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    if (canRegenerate && !isRegeneratingThisMessage) {
                        TextButton(
                            onClick = onRegenerateClick,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Tạo lại",
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tạo lại", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (!message.modelName.isNullOrBlank()) {
                    Text(
                        text = message.modelName.substringAfterLast('/'),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "ChatMessageBubbles - Light")
@Composable
private fun ChatMessageBubbleLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ChatMessageBubble(
                    message = ChatMessage(
                        id = "m1",
                        conversationId = "c1",
                        role = MessageRole.USER,
                        content = "Độ phức tạp tìm kiếm của cây nhị phân tìm kiếm là bao nhiêu?",
                        messageOrder = 1,
                        modelName = null,
                        sources = emptyList(),
                        createdAt = "2026-12-01T10:00:00Z"
                    ),
                    canRegenerate = false,
                    isRegeneratingThisMessage = false,
                    onSourceClick = {},
                    onRegenerateClick = {},
                    onCopiedFeedback = {}
                )
                ChatMessageBubble(
                    message = ChatMessage(
                        id = "m2",
                        conversationId = "c1",
                        role = MessageRole.ASSISTANT,
                        content = "Theo tài liệu, độ phức tạp trung bình là **`O(log n)`** và trường hợp xấu nhất khi cây suy biến là **`O(n)`**.",
                        messageOrder = 2,
                        modelName = "openai/gpt-4o-mini",
                        sources = listOf(
                            MessageSource("s1", "d1", "CTDL Chương 4", "q1", 12, "excerpt", 0.84, 1, 1)
                        ),
                        createdAt = "2026-12-01T10:00:05Z"
                    ),
                    canRegenerate = true,
                    isRegeneratingThisMessage = false,
                    onSourceClick = {},
                    onRegenerateClick = {},
                    onCopiedFeedback = {}
                )
            }
        }
    }
}
