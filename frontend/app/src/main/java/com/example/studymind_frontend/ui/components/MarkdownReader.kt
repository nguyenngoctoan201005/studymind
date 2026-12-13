package com.example.studymind_frontend.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.ui.theme.JetBrainsMonoFontFamily
import com.example.studymind_frontend.ui.theme.StudyMindCodeTextStyle
import com.example.studymind_frontend.ui.theme.StudyMindTheme
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

/**
 * Shared Component #7: Calm Academic Markdown Reader.
 * Supports headings, nested bullet/ordered lists, inline bold/italic/code/links,
 * blockquotes, horizontally scrollable tables, JetBrains Mono code blocks, and native selection/copy.
 */
@Composable
fun MarkdownReader(
    markdown: String,
    modifier: Modifier = Modifier,
    onCodeCopied: (() -> Unit)? = null
) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val spacing = StudyMindThemeDefaults.spacing
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant
    val inlineCodeColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            else -> MaterialTheme.typography.labelLarge
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor, linkColor),
                            style = style,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    is MarkdownBlock.Paragraph -> {
                        Text(
                            text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor, linkColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    is MarkdownBlock.BulletItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 16).dp)
                        ) {
                            Text(
                                text = if (block.indentLevel == 0) "•" else "◦",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(18.dp)
                            )
                            Text(
                                text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor, linkColor),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.OrderedItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 16).dp)
                        ) {
                            Text(
                                text = "${block.number}.",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.widthIn(min = 24.dp)
                            )
                            Text(
                                text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor, linkColor),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.Quote -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor, linkColor),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm)
                                )
                            }
                        }
                    }

                    is MarkdownBlock.CodeBlock -> {
                        MarkdownCodeBlockView(
                            language = block.language,
                            code = block.code,
                            onCopied = onCodeCopied
                        )
                    }

                    is MarkdownBlock.MathBlock -> {
                        MathFormulaBlock(
                            latex = block.latex,
                            onCopied = onCodeCopied
                        )
                    }

                    is MarkdownBlock.Table -> {
                        MarkdownTableView(
                            headers = block.headers,
                            rows = block.rows,
                            inlineCodeBg = inlineCodeBg,
                            inlineCodeColor = inlineCodeColor,
                            linkColor = linkColor
                        )
                    }

                    MarkdownBlock.HorizontalRule -> {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = spacing.xs)
                        )
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MarkdownCodeBlockView(
    language: String?,
    code: String,
    onCopied: (() -> Unit)?
) {
    val clipboard = LocalClipboardManager.current
    val spacing = StudyMindThemeDefaults.spacing

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.md, end = spacing.xs, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language?.lowercase() ?: "code",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        onCopied?.invoke()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Sao chép mã",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(spacing.md)
            ) {
                Text(
                    text = code,
                    style = StudyMindCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableView(
    headers: List<String>,
    rows: List<List<String>>,
    inlineCodeBg: Color,
    inlineCodeColor: Color,
    linkColor: Color
) {
    val columnCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (columnCount == 0) return

    val dividerColor = MaterialTheme.colorScheme.outlineVariant
    val cellDividerColor = dividerColor.copy(alpha = 0.65f)
    val headerBg = MaterialTheme.colorScheme.surfaceVariant
    val stripeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
    val scrollState = rememberScrollState()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, dividerColor)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val availableWidthDp = maxWidth.value.coerceAtLeast(220f)
            val columnWidthsDp = remember(headers, rows, columnCount, availableWidthDp) {
                computeTableColumnWidthsDp(
                    headers = headers,
                    rows = rows,
                    columnCount = columnCount,
                    availableWidthDp = availableWidthDp
                )
            }
            val columnWidths: List<Dp> = columnWidthsDp.map { it.dp }
            val dividerCount = (columnCount - 1).coerceAtLeast(0)
            val totalTableWidth: Dp = (columnWidthsDp.sum() + dividerCount).dp

            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                ) {
                    Column(modifier = Modifier.width(totalTableWidth)) {
                        // Header row
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .height(IntrinsicSize.Min)
                                .background(headerBg)
                        ) {
                            for (col in 0 until columnCount) {
                                if (col > 0) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(cellDividerColor)
                                    )
                                }
                                val cellText = headers.getOrNull(col).orEmpty()
                                Box(
                                    modifier = Modifier
                                        .width(columnWidths[col])
                                        .fillMaxHeight()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = parseInlineMarkdown(cellText, inlineCodeBg, inlineCodeColor, linkColor),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.width(totalTableWidth),
                            thickness = 1.dp,
                            color = dividerColor
                        )

                        // Body rows
                        rows.forEachIndexed { rowIndex, row ->
                            if (rowIndex > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.width(totalTableWidth),
                                    thickness = 1.dp,
                                    color = cellDividerColor
                                )
                            }
                            val rowBg = if (rowIndex % 2 == 1) stripeBg else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .width(totalTableWidth)
                                    .height(IntrinsicSize.Min)
                                    .background(rowBg)
                            ) {
                                for (col in 0 until columnCount) {
                                    if (col > 0) {
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .fillMaxHeight()
                                                .background(cellDividerColor)
                                        )
                                    }
                                    val cellText = row.getOrNull(col).orEmpty()
                                    Box(
                                        modifier = Modifier
                                            .width(columnWidths[col])
                                            .fillMaxHeight()
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.TopStart
                                    ) {
                                        Text(
                                            text = parseInlineMarkdown(cellText, inlineCodeBg, inlineCodeColor, linkColor),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (scrollState.maxValue > 0) {
                    HorizontalDivider(thickness = 1.dp, color = cellDividerColor)
                    val hintText = when {
                        scrollState.value <= 4 -> "Vuốt sang phải để xem thêm cột →"
                        scrollState.value >= scrollState.maxValue - 4 -> "← Vuốt sang trái để quay lại"
                        else -> "← Vuốt ngang để xem đầy đủ bảng →"
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(headerBg.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

internal fun computeTableColumnWidthsDp(
    headers: List<String>,
    rows: List<List<String>>,
    columnCount: Int,
    availableWidthDp: Float
): List<Float> {
    if (columnCount <= 0) return emptyList()

    val dividersDp = (columnCount - 1).coerceAtLeast(0).toFloat()
    val usableAvailable = (availableWidthDp - dividersDp).coerceAtLeast(columnCount * 60f)

    val minWidths = FloatArray(columnCount)
    val preferredWidths = FloatArray(columnCount)

    for (col in 0 until columnCount) {
        val headerLen = estimateCellDisplayLength(headers.getOrNull(col).orEmpty())
        val maxBodyLen = rows.maxOfOrNull { estimateCellDisplayLength(it.getOrNull(col).orEmpty()) } ?: 0
        val longestLen = maxOf(headerLen, maxBodyLen)

        val headerMin = (headerLen * 7.6f + 22f).coerceIn(58f, 118f)
        val colMin = when {
            maxBodyLen <= 10 -> headerMin.coerceAtLeast(58f)
            maxBodyLen <= 28 -> headerMin.coerceAtLeast(88f)
            else -> headerMin.coerceAtLeast(136f)
        }

        val desired = when {
            longestLen <= 10 -> colMin.coerceAtLeast((longestLen * 8.0f + 22f).coerceAtMost(96f))
            longestLen <= 32 -> (longestLen * 5.0f + 28f).coerceIn(colMin, 140f)
            else -> (138f + (longestLen - 32) * 1.4f).coerceIn(colMin, 224f)
        }

        minWidths[col] = colMin
        preferredWidths[col] = desired
    }

    val preferredSum = preferredWidths.sum()
    val minSum = minWidths.sum()

    // 1. Table fits comfortably -> expand proportionally to fill container width cleanly.
    if (preferredSum <= usableAvailable) {
        val extra = usableAvailable - preferredSum
        val weightSum = preferredSum.coerceAtLeast(1f)
        return List(columnCount) { col ->
            preferredWidths[col] + extra * (preferredWidths[col] / weightSum)
        }
    }

    // 2. Slightly wider than container, but still readable if compressed to minWidths -> fit without horizontal scroll!
    if (minSum <= usableAvailable && columnCount <= 3) {
        val slackAvailable = usableAvailable - minSum
        val totalSlack = (preferredSum - minSum).coerceAtLeast(1f)
        return List(columnCount) { col ->
            val colSlack = (preferredWidths[col] - minWidths[col]).coerceAtLeast(0f)
            minWidths[col] + slackAvailable * (colSlack / totalSlack)
        }
    }

    // 3. Truly wide table -> keep readable fixed column widths and scroll horizontally.
    return preferredWidths.toList()
}

private val INLINE_MD_SYNTAX_REGEX = Regex("""\*\*|__|~~|`""")

private fun estimateCellDisplayLength(cell: String): Int {
    if (cell.isBlank()) return 0
    val plain = INLINE_MD_SYNTAX_REGEX.replace(cell, "")
    return plain.lines().maxOfOrNull { it.trim().length } ?: 0
}

internal fun parseInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    inlineCodeColor: Color,
    linkColor: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = text.length

    while (i < len) {
        // Inline code: `...`
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                pushStyle(
                    SpanStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        background = inlineCodeBg,
                        color = inlineCodeColor
                    )
                )
                append(" ${text.substring(i + 1, end)} ")
                pop()
                i = end + 1
                continue
            }
        }

        // Inline LaTeX math: \(...\)
        if (text.startsWith("\\(", i)) {
            val end = text.indexOf("\\)", i + 2)
            if (end > i + 2) {
                val expr = text.substring(i + 2, end)
                if (expr.isNotBlank() && !expr.contains('\n')) {
                    append(LatexMathFormatter.formatInlineLatex(expr))
                    i = end + 2
                    continue
                }
            }
        }

        // Inline LaTeX math: $...$ (strict currency guard: avoids $100 / $50.00)
        if (text[i] == '$' && !text.startsWith("$$", i) && (i == 0 || text[i - 1] != '\\')) {
            val end = findClosingSingleDollar(text, i + 1)
            if (end > i + 1) {
                val candidate = text.substring(i + 1, end)
                if (LatexMathFormatter.isLikelyInlineMath(candidate)) {
                    append(LatexMathFormatter.formatInlineLatex(candidate))
                    i = end + 1
                    continue
                }
            }
        }

        // Bold: **...** or __...__
        if ((text.startsWith("**", i) || text.startsWith("__", i))) {
            val delimiter = text.substring(i, i + 2)
            val end = text.indexOf(delimiter, i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                append(parseInlineMarkdown(text.substring(i + 2, end), inlineCodeBg, inlineCodeColor, linkColor))
                pop()
                i = end + 2
                continue
            }
        }

        // Strikethrough: ~~...~~
        if (text.startsWith("~~", i)) {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(text.substring(i + 2, end))
                pop()
                i = end + 2
                continue
            }
        }

        // Italic: *...*
        if (text[i] == '*' && !text.startsWith("**", i)) {
            val end = text.indexOf('*', i + 1)
            if (end > i + 1) {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(text.substring(i + 1, end))
                pop()
                i = end + 1
                continue
            }
        }

        // Markdown link: [label](url)
        if (text[i] == '[') {
            val closeBracket = text.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = text.substring(i + 1, closeBracket)
                    pushStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                    append(label)
                    pop()
                    i = closeParen + 1
                    continue
                }
            }
        }

        append(text[i])
        i++
    }
}

private fun findClosingSingleDollar(text: String, startIndex: Int): Int {
    var idx = startIndex
    while (idx < text.length) {
        val ch = text[idx]
        if (ch == '\n') return -1
        if (ch == '$' && (idx == 0 || text[idx - 1] != '\\') && (idx + 1 >= text.length || text[idx + 1] != '$')) {
            return idx
        }
        idx++
    }
    return -1
}

@Preview(showBackground = true, name = "MarkdownReader - Light")
@Composable
private fun MarkdownReaderLightPreview() {
    StudyMindTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            MarkdownReader(
                markdown = SAMPLE_MARKDOWN,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Preview(showBackground = true, name = "MarkdownReader - Dark")
@Composable
private fun MarkdownReaderDarkPreview() {
    StudyMindTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            MarkdownReader(
                markdown = SAMPLE_MARKDOWN,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

private val SAMPLE_MARKDOWN = """
## Tổng quan thuật toán sắp xếp

Tài liệu trình bày nhóm thuật toán **QuickSort** và *MergeSort* kèm phân tích độ phức tạp `O(n log n)`.

- **QuickSort**: phân hoạch tại chỗ bằng `pivot`.
  - Trường hợp xấu nhất: `O(n^2)`.
- **MergeSort**: ổn định, cần bộ nhớ phụ `O(n)`.

| Thuật toán | Trung bình | Bộ nhớ phụ |
| --- | --- | --- |
| QuickSort | O(n log n) | O(log n) |
| MergeSort | O(n log n) | O(n) |

```kotlin
fun binarySearch(arr: IntArray, target: Int): Int = arr.binarySearch(target)
```
""".trimIndent()
