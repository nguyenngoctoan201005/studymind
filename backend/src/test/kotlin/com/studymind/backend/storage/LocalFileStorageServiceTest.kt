package com.studymind.backend.storage

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.storage.config.StorageProperties
import com.studymind.backend.storage.service.LocalFileStorageService
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Path

class LocalFileStorageServiceTest {

    @TempDir
    lateinit var tempDir: Path

    private fun createValidPdfBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.save(out)
        }
        return out.toByteArray()
    }

    private fun createService(maxBytes: Long = 1024L * 1024L): LocalFileStorageService =
        LocalFileStorageService(StorageProperties(tempDir.toString(), maxBytes)).apply { init() }

    @Test
    fun `should store, read, check existence, and delete a valid PDF using UUID filename`() {
        val service = createService()
        val pdfBytes = createValidPdfBytes()

        val stored = service.storePdf(ByteArrayInputStream(pdfBytes), pdfBytes.size.toLong(), "user-123")

        assertTrue(stored.relativePath.startsWith("user-123/"))
        assertTrue(stored.storedFileName.endsWith(".pdf"))
        assertEquals(pdfBytes.size.toLong(), stored.fileSize)
        assertEquals(1, stored.pageCount)
        assertTrue(service.exists(stored.relativePath))
        assertArrayEquals(pdfBytes, service.loadBytes(stored.relativePath))
        assertTrue(service.loadAsResource(stored.relativePath).isReadable)

        assertTrue(service.delete(stored.relativePath))
        assertFalse(service.exists(stored.relativePath))
    }

    @Test
    fun `should support staged deletion, rollback restore, and post-commit purge`() {
        val service = createService()
        val pdfBytes = createValidPdfBytes()
        val stored = service.storePdf(ByteArrayInputStream(pdfBytes), pdfBytes.size.toLong(), "user-stage")

        val stagedPath = service.stageForDeletion(stored.relativePath)
        assertTrue(stagedPath != null)
        assertFalse(service.exists(stored.relativePath))
        assertTrue(service.exists(stagedPath!!))

        // Simulate rollback restore
        service.restoreStagedFile(stagedPath, stored.relativePath)
        assertTrue(service.exists(stored.relativePath))
        assertFalse(service.exists(stagedPath))
        assertArrayEquals(pdfBytes, service.loadBytes(stored.relativePath))

        // Stage again and purge (simulate commit)
        val stagedAgain = service.stageForDeletion(stored.relativePath)!!
        assertTrue(service.purgeStagedFile(stagedAgain))
        assertFalse(service.exists(stagedAgain))
        assertFalse(service.exists(stored.relativePath))
    }

    @Test
    fun `should reject non-PDF content with 415 and malformed PDF structure with 400`() {
        val service = createService()

        val plainText = "Hello world, not a PDF".toByteArray()
        val ex1 = assertThrows<BusinessException> {
            service.storePdf(ByteArrayInputStream(plainText), plainText.size.toLong())
        }
        assertEquals(ErrorCode.UNSUPPORTED_FILE_TYPE, ex1.errorCode)

        val spoofedPdf = "%PDF-1.7\n<script>alert('xss')</script>".toByteArray()
        val ex2 = assertThrows<BusinessException> {
            service.storePdf(ByteArrayInputStream(spoofedPdf), spoofedPdf.size.toLong())
        }
        assertEquals(ErrorCode.INVALID_PDF_FILE, ex2.errorCode)
    }

    @Test
    fun `should reject file exceeding maxFileSizeBytes with 413 FILE_TOO_LARGE`() {
        val service = createService(maxBytes = 100L)
        val pdfBytes = createValidPdfBytes()

        val ex = assertThrows<BusinessException> {
            service.storePdf(ByteArrayInputStream(pdfBytes), pdfBytes.size.toLong())
        }
        assertEquals(ErrorCode.FILE_TOO_LARGE, ex.errorCode)
    }

    @Test
    fun `should block Path Traversal attempts across all storage operations`() {
        val service = createService()
        val pdfBytes = createValidPdfBytes()

        val traversalSubDirs = listOf("../escape", "a/../../escape", "/etc", "user\\nested", "bad:dir")
        for (badDir in traversalSubDirs) {
            val ex = assertThrows<BusinessException> {
                service.storePdf(ByteArrayInputStream(pdfBytes), pdfBytes.size.toLong(), badDir)
            }
            assertEquals(ErrorCode.INVALID_FILE_PATH, ex.errorCode)
        }

        val traversalPaths = listOf("../outside.pdf", "sub/../../outside.pdf", "/etc/passwd", "C:\\Windows\\win.ini", "bad\u0000.pdf")
        for (badPath in traversalPaths) {
            assertEquals(ErrorCode.INVALID_FILE_PATH, assertThrows<BusinessException> { service.exists(badPath) }.errorCode)
            assertEquals(ErrorCode.INVALID_FILE_PATH, assertThrows<BusinessException> { service.loadBytes(badPath) }.errorCode)
            assertEquals(ErrorCode.INVALID_FILE_PATH, assertThrows<BusinessException> { service.delete(badPath) }.errorCode)
        }
    }
}
