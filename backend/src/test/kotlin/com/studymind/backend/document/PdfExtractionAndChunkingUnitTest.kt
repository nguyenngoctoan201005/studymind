package com.studymind.backend.document

import com.studymind.backend.ai.chunking.ChunkingService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.document.service.ExtractedPage
import com.studymind.backend.document.service.PdfExtractionService
import com.studymind.backend.document.service.TextPreprocessingService
import com.studymind.backend.storage.config.StorageProperties
import com.studymind.backend.storage.service.LocalFileStorageService
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import java.util.UUID

class PdfExtractionAndChunkingUnitTest {

    @TempDir
    lateinit var tempDir: Path

    private fun createStorage(): LocalFileStorageService =
        LocalFileStorageService(StorageProperties(tempDir.toString(), 5 * 1024 * 1024L)).apply { init() }

    private fun createPdfWithPages(pageLines: List<List<String>>, encrypted: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            val arialFile = File("C:\\Windows\\Fonts\\arial.ttf")
            val font = if (arialFile.exists()) {
                PDType0Font.load(doc, arialFile)
            } else {
                PDType1Font(Standard14Fonts.FontName.HELVETICA)
            }

            for (lines in pageLines) {
                val page = PDPage()
                doc.addPage(page)
                if (lines.isNotEmpty()) {
                    PDPageContentStream(doc, page).use { stream ->
                        stream.beginText()
                        stream.setFont(font, 11f)
                        stream.setLeading(14f)
                        stream.newLineAtOffset(40f, 740f)
                        for (line in lines) {
                            stream.showText(line)
                            stream.newLine()
                        }
                        stream.endText()
                    }
                }
            }

            if (encrypted) {
                val policy = StandardProtectionPolicy("owner-secret", "user-secret", AccessPermission())
                policy.encryptionKeyLength = 128
                doc.protect(policy)
            }
            doc.save(out)
        }
        return out.toByteArray()
    }

    @Test
    fun `should extract pages preserving 1-based page numbers, skip blank pages, and keep Vietnamese NFC text`() {
        val storage = createStorage()
        val props = DocumentProcessingProperties()
        val extractionService = PdfExtractionService(storage, TextPreprocessingService(), props)

        val pdfBytes = createPdfWithPages(
            listOf(
                listOf("Chương 1: Cấu trúc dữ liệu và Giải thuật.", "Độ phức tạp thời gian O(n log n)."),
                emptyList(), // Blank page 2 must be skipped while page 3 retains pageNumber = 3
                listOf("Chương 2: Lập trình hướng đối tượng.", "Đóng gói, kế thừa, đa hình và trừu tượng.")
            )
        )
        val stored = storage.storePdf(ByteArrayInputStream(pdfBytes), pdfBytes.size.toLong(), "user-extract")

        val result = extractionService.extractPages(stored.relativePath)

        assertEquals(3, result.totalPages)
        assertEquals(2, result.pages.size)
        assertEquals(1, result.pages[0].pageNumber)
        assertEquals(3, result.pages[1].pageNumber)
        assertTrue(result.pages[0].text.contains("Cấu trúc dữ liệu"))
        assertTrue(result.pages[1].text.contains("Lập trình hướng đối tượng"))
        assertTrue(Normalizer.isNormalized(result.pages[0].text, Normalizer.Form.NFC))
    }

    @Test
    fun `should reject scanned or empty-text PDF with PDF_EMPTY_CONTENT`() {
        val storage = createStorage()
        val extractionService = PdfExtractionService(storage, TextPreprocessingService(), DocumentProcessingProperties())

        val blankPdfBytes = createPdfWithPages(listOf(emptyList(), emptyList()))
        val stored = storage.storePdf(ByteArrayInputStream(blankPdfBytes), blankPdfBytes.size.toLong(), "user-empty")

        val ex = assertThrows<BusinessException> {
            extractionService.extractPages(stored.relativePath)
        }
        assertEquals(ErrorCode.PDF_EMPTY_CONTENT, ex.errorCode)
    }

    @Test
    fun `should reject encrypted PDF and PDF exceeding maxPages limit`() {
        val storage = createStorage()
        val extractionService = PdfExtractionService(
            storage,
            TextPreprocessingService(),
            DocumentProcessingProperties(maxPages = 2)
        )

        // 1. Encrypted PDF written directly into storage to simulate encrypted file on disk
        val encryptedPdf = createPdfWithPages(listOf(listOf("Secret text")), encrypted = true)
        val encryptedPath = tempDir.resolve("encrypted.pdf")
        Files.write(encryptedPath, encryptedPdf)

        val exEncrypted = assertThrows<BusinessException> {
            extractionService.extractPages("encrypted.pdf")
        }
        assertEquals(ErrorCode.PDF_EXTRACTION_ERROR, exEncrypted.errorCode)

        // 2. PDF with 3 pages exceeds maxPages = 2
        val threePagePdf = createPdfWithPages(
            listOf(listOf("Page 1"), listOf("Page 2"), listOf("Page 3"))
        )
        val storedThree = storage.storePdf(ByteArrayInputStream(threePagePdf), threePagePdf.size.toLong(), "user-limit")

        val exLimit = assertThrows<BusinessException> {
            extractionService.extractPages(storedThree.relativePath)
        }
        assertEquals(ErrorCode.PDF_EXTRACTION_ERROR, exLimit.errorCode)
    }

    @Test
    fun `preprocessing should normalize NFC, strip control chars, preserve Vietnamese, punctuation, and casing`() {
        val preprocessor = TextPreprocessingService()
        val nfdVietnamese = Normalizer.normalize("Giải tích\u0000\u0007   cao   cấp!\r\n\r\n\r\nChương 1: Giới hạn.", Normalizer.Form.NFD)

        val cleaned = preprocessor.preprocess(nfdVietnamese)

        assertTrue(Normalizer.isNormalized(cleaned, Normalizer.Form.NFC))
        assertEquals("Giải tích cao cấp!\n\nChương 1: Giới hạn.", cleaned)
        assertFalse(cleaned.contains('\u0000'))
    }

    @Test
    fun `chunking should apply overlap per page, never mix pages, preserve metadata, and produce deterministic point IDs`() {
        val props = DocumentProcessingProperties(
            chunkSizeTokens = 30,
            chunkOverlapTokens = 8,
            maxChunkCharacters = 500
        )
        val chunkingService = ChunkingService(props)

        val docId = UUID.randomUUID()
        val userId = UUID.randomUUID()

        val page1Sentences = (1..12).joinToString(" ") { idx ->
            "PageOneItem-$idx explains concept alpha$idx with clear Vietnamese example học-tập-$idx."
        }
        val page2Sentences = (1..8).joinToString(" ") { idx ->
            "PageTwoItem-$idx covers topic beta$idx for revision."
        }

        val chunksV1 = chunkingService.chunkPages(
            documentId = docId,
            userId = userId,
            processingVersion = 1,
            pages = listOf(
                ExtractedPage(pageNumber = 1, text = page1Sentences),
                ExtractedPage(pageNumber = 3, text = page2Sentences)
            )
        )

        assertTrue(chunksV1.size >= 4, "Expected multiple chunks across 2 pages, got ${chunksV1.size}")

        // Verify sequential global chunkIndex, non-empty content, and strict page separation
        chunksV1.forEachIndexed { idx, chunk ->
            assertEquals(idx, chunk.chunkIndex)
            assertEquals(docId, chunk.documentId)
            assertEquals(userId, chunk.userId)
            assertEquals(1, chunk.processingVersion)
            assertTrue(chunk.content.isNotBlank())
            assertTrue(chunk.content.length <= props.maxChunkCharacters)
            assertEquals(
                DocumentChunk.deterministicPointId(docId, 1, chunk.pageNumber, idx),
                chunk.pointId
            )
            if (chunk.pageNumber == 1) {
                assertFalse(chunk.content.contains("PageTwoItem"), "Chunk on page 1 must never mix page 3 content")
            } else {
                assertEquals(3, chunk.pageNumber)
                assertFalse(chunk.content.contains("PageOneItem"), "Chunk on page 3 must never mix page 1 content")
            }
        }

        // Verify overlap exists between consecutive chunks on page 1
        val page1Chunks = chunksV1.filter { it.pageNumber == 1 }
        assertTrue(page1Chunks.size >= 2)
        val firstChunkWords = page1Chunks[0].content.split(Regex("\\s+")).takeLast(6).toSet()
        val secondChunkWords = page1Chunks[1].content.split(Regex("\\s+")).take(12).toSet()
        assertTrue(
            firstChunkWords.intersect(secondChunkWords).isNotEmpty(),
            "Expected overlap tokens between consecutive chunks on the same page"
        )

        // Verify deterministic point IDs on same version, distinct on new version
        val chunksV1Repeat = chunkingService.chunkPages(
            documentId = docId,
            userId = userId,
            processingVersion = 1,
            pages = listOf(
                ExtractedPage(pageNumber = 1, text = page1Sentences),
                ExtractedPage(pageNumber = 3, text = page2Sentences)
            )
        )
        assertEquals(chunksV1.map { it.pointId }, chunksV1Repeat.map { it.pointId })

        val chunksV2 = chunkingService.chunkPages(
            documentId = docId,
            userId = userId,
            processingVersion = 2,
            pages = listOf(
                ExtractedPage(pageNumber = 1, text = page1Sentences),
                ExtractedPage(pageNumber = 3, text = page2Sentences)
            )
        )
        assertNotEquals(chunksV1.first().pointId, chunksV2.first().pointId)
    }

    @Test
    fun `chunking should terminate safely on very long single token and enforce maxChunksPerDocument`() {
        val props = DocumentProcessingProperties(
            chunkSizeTokens = 20,
            chunkOverlapTokens = 5,
            maxChunkCharacters = 200,
            maxChunksPerDocument = 5
        )
        val chunkingService = ChunkingService(props)

        // Single huge unbroken string should split cleanly without infinite loop
        val chunks = chunkingService.chunkPages(
            documentId = UUID.randomUUID(),
            userId = UUID.randomUUID(),
            processingVersion = 1,
            pages = listOf(ExtractedPage(1, "X".repeat(350)))
        )
        assertEquals(2, chunks.size)
        assertTrue(chunks.all { it.content.length <= 200 })

        // Exceeding maxChunksPerDocument should fail cleanly
        val hugeText = (1..200).joinToString(" ") { "word$it" }
        val ex = assertThrows<BusinessException> {
            chunkingService.chunkPages(
                documentId = UUID.randomUUID(),
                userId = UUID.randomUUID(),
                processingVersion = 1,
                pages = listOf(ExtractedPage(1, hugeText))
            )
        }
        assertEquals(ErrorCode.PDF_EXTRACTION_ERROR, ex.errorCode)
    }
}
