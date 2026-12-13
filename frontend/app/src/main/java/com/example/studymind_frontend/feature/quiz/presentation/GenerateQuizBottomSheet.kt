package com.example.studymind_frontend.feature.quiz.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.feature.quiz.domain.model.QuizDifficulty
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerateQuizBottomSheet(
    documentTitle: String,
    totalPages: Int?,
    isGenerating: Boolean,
    errorMessage: String?,
    showPageRange: Boolean = true,
    onConfirm: (questionCount: Int, difficulty: QuizDifficulty, pageFrom: Int?, pageTo: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    var questionCount by remember { mutableIntStateOf(5) }
    var difficulty by remember { mutableStateOf(QuizDifficulty.MEDIUM) }
    var pageFromText by remember { mutableStateOf("") }
    var pageToText by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { if (!isGenerating) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.xl)
                .padding(bottom = spacing.lg)
        ) {
            Text(
                text = "Tạo bài Quiz bằng AI",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Nguồn: $documentTitle${totalPages?.let { " ($it trang)" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val displayError = localError ?: errorMessage
            if (!displayError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(spacing.sm))
                InlineNoticeBanner(message = displayError, tone = NoticeTone.ERROR)
            }

            Spacer(modifier = Modifier.height(spacing.md))
            Text("Số câu hỏi", style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15).forEach { count ->
                    FilterChip(
                        selected = questionCount == count,
                        onClick = { questionCount = count },
                        enabled = !isGenerating,
                        label = { Text("$count câu") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
            Text("Độ khó", style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuizDifficulty.entries.forEach { diff ->
                    FilterChip(
                        selected = difficulty == diff,
                        onClick = { difficulty = diff },
                        enabled = !isGenerating,
                        label = { Text(diff.label) }
                    )
                }
            }

            if (showPageRange) {
                Spacer(modifier = Modifier.height(spacing.md))
                Text("Khoảng trang (tùy chọn)", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    OutlinedTextField(
                        value = pageFromText,
                        onValueChange = {
                            pageFromText = it.filter(Char::isDigit).take(4)
                            localError = null
                        },
                        enabled = !isGenerating,
                        label = { Text("Từ trang") },
                        placeholder = { Text("1") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium
                    )
                    OutlinedTextField(
                        value = pageToText,
                        onValueChange = {
                            pageToText = it.filter(Char::isDigit).take(4)
                            localError = null
                        },
                        enabled = !isGenerating,
                        label = { Text("Đến trang") },
                        placeholder = { Text(totalPages?.toString() ?: "Cuối") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.lg))
            Button(
                onClick = {
                    val from = pageFromText.toIntOrNull()
                    val to = pageToText.toIntOrNull()
                    if (from != null && from < 1) {
                        localError = "Trang bắt đầu phải >= 1."
                        return@Button
                    }
                    if (to != null && to < 1) {
                        localError = "Trang kết thúc phải >= 1."
                        return@Button
                    }
                    if (from != null && to != null && from > to) {
                        localError = "Trang bắt đầu phải nhỏ hơn hoặc bằng trang kết thúc."
                        return@Button
                    }
                    onConfirm(questionCount, difficulty, from, to)
                },
                enabled = !isGenerating,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI đang biên soạn đề...")
                } else {
                    Text("Tạo đề & Bắt đầu làm")
                }
            }
        }
    }
}
