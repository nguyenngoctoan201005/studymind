package com.example.studymind_frontend.feature.document.domain.validation

import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.feature.subject.domain.validation.SubjectValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentAndSubjectValidationTest {

    @Test
    fun `pdf selection validates extension, mime type, empty file, and 20MB limit`() {
        assertNull(
            DocumentValidation.validatePdfSelection(
                fileName = "lecture.pdf",
                mimeType = "application/pdf",
                sizeBytes = 1024L
            )
        )
        assertNull(
            DocumentValidation.validatePdfSelection(
                fileName = "notes.docx",
                mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                sizeBytes = 1024L
            )
        )
        assertNull(
            DocumentValidation.validatePdfSelection(
                fileName = "slides.pptx",
                mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                sizeBytes = 1024L
            )
        )
        assertNotNull(
            DocumentValidation.validatePdfSelection(
                fileName = "image.png",
                mimeType = "image/png",
                sizeBytes = 1024L
            )
        )
        assertNotNull(
            DocumentValidation.validatePdfSelection(
                fileName = "empty.pdf",
                mimeType = "application/pdf",
                sizeBytes = 0L
            )
        )
        assertNotNull(
            DocumentValidation.validatePdfSelection(
                fileName = "huge.pdf",
                mimeType = "application/pdf",
                sizeBytes = AppConfig.MAX_PDF_UPLOAD_BYTES + 1L
            )
        )
    }

    @Test
    fun `suggestTitleFromFileName strips pdf suffix and bounds length to 255`() {
        assertEquals("Giải tích 1", DocumentValidation.suggestTitleFromFileName("Giải tích 1.PDF"))
        val longName = "a".repeat(300) + ".pdf"
        assertEquals(255, DocumentValidation.suggestTitleFromFileName(longName).length)
    }

    @Test
    fun `subject validation enforces 1 to 150 name and 2000 description`() {
        assertNotNull(SubjectValidation.validateName("   "))
        assertNull(SubjectValidation.validateName("Hệ điều hành"))
        assertNotNull(SubjectValidation.validateName("a".repeat(151)))
        assertNull(SubjectValidation.validateDescription("a".repeat(2000)))
        assertNotNull(SubjectValidation.validateDescription("a".repeat(2001)))
    }

    @Test
    fun `detects unrecoverable scan or encrypted pdf errors`() {
        assertTrue(DocumentValidation.isLikelyUnrecoverablePdfError("PDF contains no extractable text; scanned or image-only PDFs are not supported"))
        assertFalse(DocumentValidation.isLikelyUnrecoverablePdfError("Embedding service temporarily unavailable"))
    }
}
