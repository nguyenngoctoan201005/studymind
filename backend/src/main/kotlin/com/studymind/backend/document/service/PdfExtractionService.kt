package com.studymind.backend.document.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.storage.service.FileStorageService
import org.apache.pdfbox.Loader
import org.apache.pdfbox.io.RandomAccessReadBufferedFile
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.text.PDFTextStripper
import org.springframework.stereotype.Service
import java.io.IOException

data class ExtractedPage(
    val pageNumber: Int,
    val text: String,
    val pageTitle: String? = null
)

data class PdfExtractionResult(
    val totalPages: Int,
    val pages: List<ExtractedPage>
)

@Service
class PdfExtractionService(
    private val fileStorageService: FileStorageService,
    private val textPreprocessingService: TextPreprocessingService,
    private val processingProperties: DocumentProcessingProperties
) {
    fun extractPages(filePath: String): PdfExtractionResult {
        val resource = fileStorageService.loadAsResource(filePath)
        return try {
            if (resource.isFile) {
                RandomAccessReadBufferedFile(resource.file).use { randomAccess ->
                    Loader.loadPDF(randomAccess).use { pdDocument ->
                        extractFromDocument(pdDocument)
                    }
                }
            } else {
                val bytes = resource.inputStream.use { it.readAllBytes() }
                Loader.loadPDF(bytes).use { pdDocument ->
                    extractFromDocument(pdDocument)
                }
            }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: InvalidPasswordException) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "Encrypted or password-protected PDF documents are not supported",
                cause = ex
            )
        } catch (ex: IOException) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "Failed to parse or extract text from PDF document",
                cause = ex
            )
        } catch (ex: Exception) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "Unexpected error while reading PDF document",
                cause = ex
            )
        }
    }

    private fun extractFromDocument(pdDocument: PDDocument): PdfExtractionResult {
        if (pdDocument.isEncrypted) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "Encrypted or password-protected PDF documents are not supported"
            )
        }

        val totalPages = pdDocument.numberOfPages
        if (totalPages <= 0) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "PDF document contains no pages"
            )
        }
        if (totalPages > processingProperties.maxPages) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "PDF exceeds maximum supported limit of ${processingProperties.maxPages} pages"
            )
        }

        val stripper = PDFTextStripper().apply {
            sortByPosition = true
        }

        val extractedPages = mutableListOf<ExtractedPage>()
        var cumulativeCharacters = 0

        for (pageNumber in 1..totalPages) {
            stripper.startPage = pageNumber
            stripper.endPage = pageNumber

            val rawPageText = stripper.getText(pdDocument)
            val cleanedText = textPreprocessingService.preprocess(rawPageText)
            if (cleanedText.isBlank()) {
                continue
            }

            cumulativeCharacters += cleanedText.length
            if (cumulativeCharacters > processingProperties.maxExtractedCharacters) {
                throw BusinessException(
                    errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                    message = "Extracted PDF text exceeds maximum supported size limit"
                )
            }

            extractedPages.add(
                ExtractedPage(
                    pageNumber = pageNumber,
                    text = cleanedText
                )
            )
        }

        if (extractedPages.isEmpty() || extractedPages.none { hasMeaningfulText(it.text) }) {
            throw BusinessException(ErrorCode.PDF_EMPTY_CONTENT)
        }

        val cleanedPages = textPreprocessingService.stripRepeatedHeadersAndFooters(extractedPages)

        return PdfExtractionResult(
            totalPages = totalPages,
            pages = cleanedPages
        )
    }

    private fun hasMeaningfulText(text: String): Boolean =
        text.any { it.isLetterOrDigit() }
}
