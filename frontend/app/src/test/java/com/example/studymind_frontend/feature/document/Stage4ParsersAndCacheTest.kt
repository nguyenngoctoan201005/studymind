package com.example.studymind_frontend.feature.document

import com.example.studymind_frontend.core.storage.DefaultPdfCacheManager
import com.example.studymind_frontend.feature.document.data.remote.ContentDispositionParser
import com.example.studymind_frontend.ui.components.MarkdownBlock
import com.example.studymind_frontend.ui.components.MarkdownParser
import com.example.studymind_frontend.ui.components.computeTableColumnWidthsDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class Stage4ParsersAndCacheTest {

    @Test
    fun `parses headings, lists, quotes, tables, and fenced code blocks accurately`() {
        val md = """
            # Chương 1
            Đoạn văn mở đầu với **chữ đậm**.

            - Ý chính 1
              - Ý phụ 1.1
            1. Bước một

            > Ghi chú học tập quan trọng

            | Cột A | Cột B |
            | --- | --- |
            | 1 | 2 |

            ```kotlin
            val x = 42
            ```
            ---
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)

        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertEquals(1, (blocks[0] as MarkdownBlock.Heading).level)
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks[2] is MarkdownBlock.BulletItem)
        assertEquals(0, (blocks[2] as MarkdownBlock.BulletItem).indentLevel)
        assertTrue(blocks[3] is MarkdownBlock.BulletItem)
        assertEquals(1, (blocks[3] as MarkdownBlock.BulletItem).indentLevel)
        assertTrue(blocks[4] is MarkdownBlock.OrderedItem)
        assertTrue(blocks[5] is MarkdownBlock.Quote)
        assertTrue(blocks[6] is MarkdownBlock.Table)
        val table = blocks[6] as MarkdownBlock.Table
        assertEquals(listOf("Cột A", "Cột B"), table.headers)
        assertEquals(listOf(listOf("1", "2")), table.rows)
        assertTrue(blocks[7] is MarkdownBlock.CodeBlock)
        assertEquals("kotlin", (blocks[7] as MarkdownBlock.CodeBlock).language)
        assertEquals("val x = 42", (blocks[7] as MarkdownBlock.CodeBlock).code)
        assertTrue(blocks[8] is MarkdownBlock.HorizontalRule)
    }

    @Test
    fun `table parser handles br line breaks, escaped pipes, and single-dash separators`() {
        val md = """
            | Khái niệm | Nội dung chính | Nguồn |
            | - | --- | - |
            | **A \| B** | Ý 1<br>Ý 2<br/>Ý 3 | [1] |
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val table = blocks.single() as MarkdownBlock.Table
        assertEquals(listOf("Khái niệm", "Nội dung chính", "Nguồn"), table.headers)
        assertEquals(listOf("**A | B**", "Ý 1\nÝ 2\nÝ 3", "[1]"), table.rows.single())
    }

    @Test
    fun `table column width computation fits 3-column academic tables cleanly and gives prose column priority`() {
        val headers = listOf("Khái niệm", "Nội dung chính", "Nguồn")
        val rows = listOf(
            listOf("**Độc lập, tự chủ**", "Chính sách đối ngoại phải độc lập, tự chủ, không phụ thuộc vào bất kỳ quốc gia nào.", "[1]"),
            listOf("**Đa phương hóa & đa dạng hóa**", "Thúc đẩy quan hệ đa phương, đa dạng với mọi quốc gia, tổ chức quốc tế và các Đảng cầm quyền.", "[2]")
        )

        val widths = computeTableColumnWidthsDp(
            headers = headers,
            rows = rows,
            columnCount = 3,
            availableWidthDp = 330f
        )

        assertEquals(3, widths.size)
        // Prose column should be widest, source column should stay compact
        assertTrue(widths[1] > widths[0])
        assertTrue(widths[0] > widths[2])
        // Total widths + 2 dividers should fit neatly in 330dp on mobile
        assertEquals(328f, widths.sum(), 0.5f)
    }

    @Test
    fun `paragraph parser preserves single line breaks for multiple-choice options`() {
        val md = """
            A. 1996
            B. 2001
            C. 2006
            D. 2011
            **Đáp án đúng:** B
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val paragraph = blocks.single() as MarkdownBlock.Paragraph
        assertEquals("A. 1996\nB. 2001\nC. 2006\nD. 2011\n**Đáp án đúng:** B", paragraph.text)
    }

    @Test
    fun `extracts UTF-8 Vietnamese filename from RFC 5987 Content-Disposition`() {
        val header = """attachment; filename="fallback.pdf"; filename*=UTF-8''Gi%C3%A1o%20tr%C3%ACnh%20OOP.pdf"""
        val fileName = ContentDispositionParser.extractFileName(header, "default.pdf")
        assertEquals("Giáo trình OOP.pdf", fileName)

        val pptxHeader = """attachment; filename="slides.pptx"; filename*=UTF-8''B%C3%A0i%20tr%C3%ACnh%20b%C3%A0y.pptx"""
        val pptxName = ContentDispositionParser.extractFileName(
            contentDisposition = pptxHeader,
            fallback = "slides.pptx",
            contentType = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        )
        assertEquals("Bài trình bày.pptx", pptxName)

        val docxHeader = """attachment; filename="notes.docx"; filename*=UTF-8''%C4%90%E1%BB%81%20c%C6%B0%C6%A1ng.docx"""
        val docxName = ContentDispositionParser.extractFileName(
            contentDisposition = docxHeader,
            fallback = "notes.docx",
            contentType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        )
        assertEquals("Đề cương.docx", docxName)
    }

    @Test
    fun `account-scoped PdfCacheManager isolates files between users`() {
        val tempDir = Files.createTempDirectory("studymind_scope_cache").toFile()
        try {
            val cache = DefaultPdfCacheManager(tempDir)
            val f1 = cache.targetPdfFile("doc-1", 1, userId = "user-A")
            val f2 = cache.targetPdfFile("doc-1", 1, userId = "user-B")
            assertNotEquals(f1.canonicalPath, f2.canonicalPath)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
