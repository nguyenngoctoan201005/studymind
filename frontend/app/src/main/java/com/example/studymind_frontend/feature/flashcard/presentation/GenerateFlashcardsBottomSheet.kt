package com.example.studymind_frontend.feature.flashcard.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.studymind_frontend.ui.components.InlineNoticeBanner
import com.example.studymind_frontend.ui.components.NoticeTone
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

sealed interface PageRangeValidationResult {
    data class Valid(val pageFrom: Int?, val pageTo: Int?) : PageRangeValidationResult
    data class Invalid(
        val message: String,
        val fromError: Boolean = false,
        val toError: Boolean = false
    ) : PageRangeValidationResult
}

internal fun validateDocumentPageRange(
    pageFromText: String,
    pageToText: String,
    totalPages: Int?,
    required: Boolean
): PageRangeValidationResult {
    if (!required) {
        return PageRangeValidationResult.Valid(pageFrom = null, pageTo = null)
    }

    val trimmedFrom = pageFromText.trim()
    val trimmedTo = pageToText.trim()
    if (trimmedFrom.isEmpty() || trimmedTo.isEmpty()) {
        val rangeHint = totalPages?.let { " (từ 1 đến $it)" } ?: ""
        return PageRangeValidationResult.Invalid(
            message = "Vui lòng nhập đầy đủ trang bắt đầu và trang kết thúc$rangeHint.",
            fromError = trimmedFrom.isEmpty(),
            toError = trimmedTo.isEmpty()
        )
    }

    val from = trimmedFrom.toIntOrNull()
    val to = trimmedTo.toIntOrNull()
    if (from == null || from < 1) {
        return PageRangeValidationResult.Invalid(
            message = "Trang bắt đầu phải là số nguyên lớn hơn hoặc bằng 1.",
            fromError = true
        )
    }
    if (to == null || to < 1) {
        return PageRangeValidationResult.Invalid(
            message = "Trang kết thúc phải là số nguyên lớn hơn hoặc bằng 1.",
            toError = true
        )
    }
    if (totalPages != null && from > totalPages) {
        return PageRangeValidationResult.Invalid(
            message = "Trang bắt đầu ($from) không được vượt quá tổng số trang của tài liệu ($totalPages trang).",
            fromError = true
        )
    }
    if (totalPages != null && to > totalPages) {
        return PageRangeValidationResult.Invalid(
            message = "Trang kết thúc ($to) không được vượt quá tổng số trang của tài liệu ($totalPages trang).",
            toError = true
        )
    }
    if (from > to) {
        return PageRangeValidationResult.Invalid(
            message = "Trang bắt đầu phải nhỏ hơn hoặc bằng trang kết thúc.",
            fromError = true,
            toError = true
        )
    }
    return PageRangeValidationResult.Valid(pageFrom = from, pageTo = to)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerateFlashcardsBottomSheet(
    documentTitle: String,
    totalPages: Int?,
    isGenerating: Boolean,
    errorMessage: String?,
    showPageRange: Boolean = true,
    onConfirm: (cardCount: Int, pageFrom: Int?, pageTo: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val spacing = StudyMindThemeDefaults.spacing
    var cardCount by remember { mutableIntStateOf(10) }
    var pageFromText by remember { mutableStateOf("") }
    var pageToText by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var fromFieldError by remember { mutableStateOf(false) }
    var toFieldError by remember { mutableStateOf(false) }

    val fromVal = pageFromText.toIntOrNull()
    val toVal = pageToText.toIntOrNull()
    val liveFromOutOfRange = showPageRange && totalPages != null && fromVal != null && fromVal > totalPages
    val liveToOutOfRange = showPageRange && totalPages != null && toVal != null && toVal > totalPages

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
                text = "Tạo bộ Flashcards bằng AI",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Nguồn: $documentTitle${totalPages?.let { " ($it trang)" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val liveRangeError = when {
                liveFromOutOfRange -> "Trang bắt đầu ($fromVal) vượt quá tổng số trang của tài liệu ($totalPages trang)."
                liveToOutOfRange -> "Trang kết thúc ($toVal) vượt quá tổng số trang của tài liệu ($totalPages trang)."
                else -> null
            }
            val displayError = liveRangeError ?: localError ?: errorMessage
            if (!displayError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(spacing.sm))
                InlineNoticeBanner(message = displayError, tone = NoticeTone.ERROR)
            }

            Spacer(modifier = Modifier.height(spacing.md))
            Text("Số lượng thẻ", style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 20).forEach { count ->
                    FilterChip(
                        selected = cardCount == count,
                        onClick = { cardCount = count },
                        enabled = !isGenerating,
                        label = { Text("$count thẻ") }
                    )
                }
            }

            if (showPageRange) {
                Spacer(modifier = Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Khoảng trang${totalPages?.let { " (1–$it)" } ?: ""}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (totalPages != null && totalPages >= 1) {
                        TextButton(
                            onClick = {
                                pageFromText = "1"
                                pageToText = totalPages.toString()
                                localError = null
                                fromFieldError = false
                                toFieldError = false
                            },
                            enabled = !isGenerating,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Toàn bộ (1–$totalPages)", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    OutlinedTextField(
                        value = pageFromText,
                        onValueChange = {
                            pageFromText = it.filter(Char::isDigit).take(4)
                            localError = null
                            fromFieldError = false
                        },
                        enabled = !isGenerating,
                        isError = fromFieldError || liveFromOutOfRange,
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
                            toFieldError = false
                        },
                        enabled = !isGenerating,
                        isError = toFieldError || liveToOutOfRange,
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
                    when (
                        val validation = validateDocumentPageRange(
                            pageFromText = pageFromText,
                            pageToText = pageToText,
                            totalPages = totalPages,
                            required = showPageRange
                        )
                    ) {
                        is PageRangeValidationResult.Invalid -> {
                            localError = validation.message
                            fromFieldError = validation.fromError
                            toFieldError = validation.toError
                        }
                        is PageRangeValidationResult.Valid -> {
                            localError = null
                            fromFieldError = false
                            toFieldError = false
                            onConfirm(cardCount, validation.pageFrom, validation.pageTo)
                        }
                    }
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
                    Text("AI đang tạo thẻ ghi nhớ...")
                } else {
                    Text("Tạo bộ Flashcards")
                }
            }
        }
    }
}
