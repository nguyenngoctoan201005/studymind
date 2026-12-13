package com.example.studymind_frontend.ui.components

/**
 * Lightweight block-level Markdown AST used by [MarkdownReader] for AI summaries and RAG answers.
 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock
    data class OrderedItem(val indentLevel: Int, val number: String, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
    data class MathBlock(val latex: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
}

object MarkdownParser {

    private val HEADING_REGEX = Regex("""^(#{1,4})\s+(.+)$""")
    private val BULLET_REGEX = Regex("""^(\s*)[-*+]\s+(.+)$""")
    private val ORDERED_REGEX = Regex("""^(\s*)(\d+)[.)]\s+(.+)$""")
    private val HORIZONTAL_RULE_REGEX = Regex("""^\s*([-*_])\s*\1\s*\1[\s\-*_]*$""")
    private val TABLE_SEPARATOR_REGEX = Regex("""^\s*\|?\s*:?-{1,}:?\s*(\|\s*:?-{1,}:?\s*)+\|?\s*$""")
    private val HTML_BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()

        val lines = markdown.replace("\r\n", "\n").replace("\r", "\n").lines()
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 1. Fenced code block (``` or ~~~)
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fence = if (trimmed.startsWith("```")) "```" else "~~~"
                val lang = trimmed.removePrefix(fence).trim().ifEmpty { null }
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing fence
                blocks.add(MarkdownBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n")))
                continue
            }

            // 1b. Display Math Block: $$...$$ or \[...\]
            if (trimmed.startsWith("$$")) {
                val afterOpen = trimmed.removePrefix("$$")
                val sameLineClose = afterOpen.indexOf("$$")
                if (sameLineClose >= 0 && afterOpen.substring(0, sameLineClose).isNotBlank()) {
                    val latex = afterOpen.substring(0, sameLineClose).trim()
                    blocks.add(MarkdownBlock.MathBlock(latex = latex))
                    i++
                    continue
                }
                val mathLines = mutableListOf<String>()
                if (afterOpen.isNotBlank()) {
                    mathLines.add(afterOpen.trim())
                }
                i++
                while (i < lines.size) {
                    val curTrim = lines[i].trim()
                    if (curTrim.endsWith("$$")) {
                        val beforeClose = curTrim.removeSuffix("$$").trim()
                        if (beforeClose.isNotEmpty()) mathLines.add(beforeClose)
                        i++
                        break
                    }
                    mathLines.add(lines[i])
                    i++
                }
                val latexBody = mathLines.joinToString("\n").trim()
                if (latexBody.isNotEmpty()) {
                    blocks.add(MarkdownBlock.MathBlock(latex = latexBody))
                }
                continue
            }

            if (trimmed.startsWith("\\[")) {
                val afterOpen = trimmed.removePrefix("\\[")
                val sameLineClose = afterOpen.indexOf("\\]")
                if (sameLineClose >= 0) {
                    val latex = afterOpen.substring(0, sameLineClose).trim()
                    if (latex.isNotEmpty()) blocks.add(MarkdownBlock.MathBlock(latex = latex))
                    i++
                    continue
                }
                val mathLines = mutableListOf<String>()
                if (afterOpen.isNotBlank()) mathLines.add(afterOpen.trim())
                i++
                while (i < lines.size) {
                    val curTrim = lines[i].trim()
                    if (curTrim.endsWith("\\]")) {
                        val beforeClose = curTrim.removeSuffix("\\]").trim()
                        if (beforeClose.isNotEmpty()) mathLines.add(beforeClose)
                        i++
                        break
                    }
                    mathLines.add(lines[i])
                    i++
                }
                val latexBody = mathLines.joinToString("\n").trim()
                if (latexBody.isNotEmpty()) {
                    blocks.add(MarkdownBlock.MathBlock(latex = latexBody))
                }
                continue
            }

            // 2. Horizontal rule
            if (HORIZONTAL_RULE_REGEX.matches(trimmed)) {
                blocks.add(MarkdownBlock.HorizontalRule)
                i++
                continue
            }

            // 3. Heading
            HEADING_REGEX.matchEntire(trimmed)?.let { match ->
                blocks.add(
                    MarkdownBlock.Heading(
                        level = match.groupValues[1].length.coerceIn(1, 4),
                        text = match.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            // 4. Markdown Table (header line + separator line)
            if (trimmed.contains("|") && i + 1 < lines.size && TABLE_SEPARATOR_REGEX.matches(lines[i + 1])) {
                val headers = splitTableRow(trimmed)
                i += 2 // skip header + separator
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                    val rowCells = splitTableRow(lines[i].trim())
                    if (rowCells.isNotEmpty()) {
                        rows.add(rowCells)
                    }
                    i++
                }
                if (headers.isNotEmpty()) {
                    blocks.add(MarkdownBlock.Table(headers = headers, rows = rows))
                }
                continue
            }

            // 5. Blockquote
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                blocks.add(MarkdownBlock.Quote(quoteLines.joinToString("\n")))
                continue
            }

            // 6. Bullet item
            BULLET_REGEX.matchEntire(rawLine)?.let { match ->
                val indent = (match.groupValues[1].length / 2).coerceIn(0, 3)
                blocks.add(MarkdownBlock.BulletItem(indentLevel = indent, text = match.groupValues[2].trim()))
                i++
                continue
            }

            // 7. Ordered list item
            ORDERED_REGEX.matchEntire(rawLine)?.let { match ->
                val indent = (match.groupValues[1].length / 2).coerceIn(0, 3)
                blocks.add(
                    MarkdownBlock.OrderedItem(
                        indentLevel = indent,
                        number = match.groupValues[2],
                        text = match.groupValues[3].trim()
                    )
                )
                i++
                continue
            }

            // 8. Paragraph (coalesce consecutive plain lines)
            val paragraphLines = mutableListOf<String>()
            while (i < lines.size) {
                val nextRaw = lines[i]
                val nextTrim = nextRaw.trim()
                if (nextTrim.isEmpty() ||
                    nextTrim.startsWith("```") ||
                    nextTrim.startsWith("~~~") ||
                    nextTrim.startsWith("$$") ||
                    nextTrim.startsWith("\\[") ||
                    nextTrim.startsWith(">") ||
                    HEADING_REGEX.matches(nextTrim) ||
                    BULLET_REGEX.matches(nextRaw) ||
                    ORDERED_REGEX.matches(nextRaw) ||
                    HORIZONTAL_RULE_REGEX.matches(nextTrim) ||
                    (nextTrim.contains("|") && i + 1 < lines.size && TABLE_SEPARATOR_REGEX.matches(lines[i + 1]))
                ) {
                    break
                }
                paragraphLines.add(nextTrim)
                i++
            }
            if (paragraphLines.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paragraphLines.joinToString("\n")))
            }
        }

        return blocks
    }

    private fun splitTableRow(line: String): List<String> {
        val trimmed = line.trim()
        val start = if (trimmed.startsWith("|")) 1 else 0
        val end = if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) trimmed.length - 1 else trimmed.length
        if (start >= end) return emptyList()

        val content = trimmed.substring(start, end)
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < content.length) {
            if (content[i] == '\\' && i + 1 < content.length && content[i + 1] == '|') {
                current.append('|')
                i += 2
            } else if (content[i] == '|') {
                cells.add(cleanTableCell(current.toString()))
                current.setLength(0)
                i++
            } else {
                current.append(content[i])
                i++
            }
        }
        cells.add(cleanTableCell(current.toString()))
        return cells
    }

    private fun cleanTableCell(raw: String): String =
        HTML_BR_REGEX.replace(raw.trim(), "\n")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
}
