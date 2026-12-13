package com.studymind.backend.document.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.storage.service.FileStorageService
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xslf.usermodel.XSLFGroupShape
import org.apache.poi.xslf.usermodel.XSLFShape
import org.apache.poi.xslf.usermodel.XSLFTable
import org.apache.poi.xslf.usermodel.XSLFTextShape
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.xwpf.usermodel.XWPFParagraph
import org.apache.poi.xwpf.usermodel.XWPFTable
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import java.io.InputStream

interface DocumentTextExtractor {
    val format: DocumentSourceFormat
    fun extract(filePath: String): PdfExtractionResult
}

@Component
class PdfDocumentExtractor(
    private val pdfExtractionService: PdfExtractionService
) : DocumentTextExtractor {
    override val format: DocumentSourceFormat = DocumentSourceFormat.PDF
    override fun extract(filePath: String): PdfExtractionResult =
        pdfExtractionService.extractPages(filePath)
}

@Component
class PptxDocumentExtractor(
    private val fileStorageService: FileStorageService,
    private val textPreprocessingService: TextPreprocessingService,
    private val processingProperties: DocumentProcessingProperties
) : DocumentTextExtractor {
    override val format: DocumentSourceFormat = DocumentSourceFormat.PPTX

    override fun extract(filePath: String): PdfExtractionResult {
        val resource = fileStorageService.loadAsResource(filePath)
        return try {
            resource.inputStream.use { stream -> extractFromStream(stream) }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: Exception) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "Failed to extract text from PPTX presentation",
                cause = ex
            )
        }
    }

    internal fun extractFromStream(inputStream: InputStream): PdfExtractionResult {
        XMLSlideShow(inputStream).use { pptx ->
            val slides = pptx.slides
            val totalSlides = slides.size
            if (totalSlides <= 0) {
                throw BusinessException(ErrorCode.PDF_EXTRACTION_ERROR, "PPTX presentation contains no slides")
            }
            if (totalSlides > processingProperties.maxPages) {
                throw BusinessException(
                    ErrorCode.PDF_EXTRACTION_ERROR,
                    "PPTX exceeds maximum supported limit of ${processingProperties.maxPages} slides"
                )
            }

            val extractedPages = mutableListOf<ExtractedPage>()
            var cumulativeChars = 0

            slides.forEachIndexed { idx, slide ->
                val pageNumber = idx + 1
                val slideTitle = slide.title?.trim()?.takeIf { it.isNotEmpty() }?.take(250)
                val sections = mutableListOf<String>()
                if (slideTitle != null) {
                    sections.add("## $slideTitle")
                }

                val shapeTexts = mutableListOf<String>()
                collectShapesText(slide.shapes, shapeTexts)
                for (block in shapeTexts) {
                    val trimmed = block.trim()
                    if (trimmed.isEmpty()) continue
                    if (slideTitle != null && trimmed.equals(slideTitle, ignoreCase = true)) continue
                    sections.add(trimmed)
                }

                val notesText = slide.notes?.shapes
                    ?.filterIsInstance<XSLFTextShape>()
                    ?.mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }
                    ?.filterNot { it.all { ch -> ch.isDigit() } }
                    ?.joinToString("\n")
                    ?.trim()
                if (!notesText.isNullOrEmpty()) {
                    sections.add("> **Ghi chú giảng viên:** $notesText")
                }

                val cleaned = textPreprocessingService.preprocess(sections.joinToString("\n\n"))
                if (cleaned.isBlank()) return@forEachIndexed

                cumulativeChars += cleaned.length
                if (cumulativeChars > processingProperties.maxExtractedCharacters) {
                    throw BusinessException(
                        ErrorCode.PDF_EXTRACTION_ERROR,
                        "Extracted PPTX text exceeds maximum supported size limit"
                    )
                }

                extractedPages.add(
                    ExtractedPage(
                        pageNumber = pageNumber,
                        text = cleaned,
                        pageTitle = slideTitle ?: "Slide $pageNumber"
                    )
                )
            }

            if (extractedPages.isEmpty() || extractedPages.none { it.text.any(Char::isLetterOrDigit) }) {
                throw BusinessException(
                    ErrorCode.PDF_EMPTY_CONTENT,
                    "PPTX presentation contains no extractable text"
                )
            }

            return PdfExtractionResult(
                totalPages = totalSlides,
                pages = extractedPages
            )
        }
    }

    private fun collectShapesText(shapes: List<XSLFShape>, out: MutableList<String>) {
        for (shape in shapes) {
            when (shape) {
                is XSLFGroupShape -> collectShapesText(shape.shapes, out)
                is XSLFTable -> {
                    val tableMd = formatSlideTableAsMarkdown(shape)
                    if (tableMd.isNotBlank()) out.add(tableMd)
                }
                is XSLFTextShape -> {
                    val paragraphs = shape.textParagraphs
                        .mapNotNull { p -> p.text?.trim()?.takeIf { it.isNotEmpty() } }
                    if (paragraphs.isNotEmpty()) {
                        out.add(paragraphs.joinToString("\n"))
                    }
                }
            }
        }
    }

    private fun formatSlideTableAsMarkdown(table: XSLFTable): String {
        val rows = table.rows.map { row ->
            row.cells.map { cell -> cell.text.orEmpty().trim().replace("\n", " ").replace("|", "\\|") }
        }.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }.coerceAtLeast(1)
        val normalized = rows.map { row -> List(colCount) { c -> row.getOrElse(c) { "" } } }
        return buildString {
            appendLine("| " + normalized.first().joinToString(" | ") + " |")
            appendLine("| " + List(colCount) { "---" }.joinToString(" | ") + " |")
            normalized.drop(1).forEach { r ->
                appendLine("| " + r.joinToString(" | ") + " |")
            }
        }.trim()
    }
}

@Component
class DocxDocumentExtractor(
    private val fileStorageService: FileStorageService,
    private val textPreprocessingService: TextPreprocessingService,
    private val processingProperties: DocumentProcessingProperties
) : DocumentTextExtractor {
    override val format: DocumentSourceFormat = DocumentSourceFormat.DOCX

    override fun extract(filePath: String): PdfExtractionResult {
        val resource = fileStorageService.loadAsResource(filePath)
        return try {
            resource.inputStream.use { stream -> extractFromStream(stream) }
        } catch (ex: BusinessException) {
            throw ex
        } catch (ex: Exception) {
            throw BusinessException(
                errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                message = "Failed to extract text from DOCX document",
                cause = ex
            )
        }
    }

    internal fun extractFromStream(inputStream: InputStream): PdfExtractionResult {
        XWPFDocument(inputStream).use { doc ->
            data class DocBlock(val text: String, val headingTitle: String? = null, val isMajorHeading: Boolean = false)

            val blocks = mutableListOf<DocBlock>()
            for (element in doc.bodyElements) {
                when (element) {
                    is XWPFParagraph -> {
                        val raw = element.text?.trim().orEmpty()
                        if (raw.isEmpty()) continue
                        val style = element.style.orEmpty().lowercase()
                        when {
                            style.contains("heading1") || style == "heading 1" || style == "title" ->
                                blocks.add(DocBlock("# $raw", headingTitle = raw.take(250), isMajorHeading = true))
                            style.contains("heading2") || style == "heading 2" ->
                                blocks.add(DocBlock("## $raw", headingTitle = raw.take(250), isMajorHeading = true))
                            style.contains("heading3") || style == "heading 3" ->
                                blocks.add(DocBlock("### $raw", headingTitle = raw.take(250), isMajorHeading = false))
                            else -> blocks.add(DocBlock(raw))
                        }
                    }
                    is XWPFTable -> {
                        val mdTable = formatWordTableAsMarkdown(element)
                        if (mdTable.isNotBlank()) {
                            blocks.add(DocBlock(mdTable))
                        }
                    }
                }
            }

            if (blocks.isEmpty()) {
                throw BusinessException(
                    ErrorCode.PDF_EMPTY_CONTENT,
                    "DOCX document contains no extractable text"
                )
            }

            val pages = mutableListOf<ExtractedPage>()
            val currentBlocks = mutableListOf<String>()
            var currentLength = 0
            var currentTitle: String? = null
            var cumulativeChars = 0

            fun flushPage() {
                if (currentBlocks.isEmpty()) return
                val cleaned = textPreprocessingService.preprocess(currentBlocks.joinToString("\n\n"))
                currentBlocks.clear()
                currentLength = 0
                if (cleaned.isBlank()) return

                cumulativeChars += cleaned.length
                if (cumulativeChars > processingProperties.maxExtractedCharacters) {
                    throw BusinessException(
                        ErrorCode.PDF_EXTRACTION_ERROR,
                        "Extracted DOCX text exceeds maximum supported size limit"
                    )
                }

                val pageNum = pages.size + 1
                if (pageNum > processingProperties.maxPages) {
                    throw BusinessException(
                        ErrorCode.PDF_EXTRACTION_ERROR,
                        "DOCX exceeds maximum supported limit of ${processingProperties.maxPages} pages"
                    )
                }
                pages.add(
                    ExtractedPage(
                        pageNumber = pageNum,
                        text = cleaned,
                        pageTitle = currentTitle ?: "Phần $pageNum"
                    )
                )
                currentTitle = null
            }

            for (block in blocks) {
                val shouldSplitForHeading = block.isMajorHeading && currentLength >= MIN_CHARS_BEFORE_HEADING_BREAK
                val shouldSplitForSize = currentLength > 0 && currentLength + block.text.length > TARGET_DOCX_PAGE_CHARS
                if (shouldSplitForHeading || shouldSplitForSize) {
                    flushPage()
                }
                if (currentTitle == null && block.headingTitle != null) {
                    currentTitle = block.headingTitle
                }
                currentBlocks.add(block.text)
                currentLength += block.text.length + 2
            }
            flushPage()

            if (pages.isEmpty() || pages.none { it.text.any(Char::isLetterOrDigit) }) {
                throw BusinessException(
                    ErrorCode.PDF_EMPTY_CONTENT,
                    "DOCX document contains no extractable text"
                )
            }

            return PdfExtractionResult(
                totalPages = pages.size,
                pages = pages
            )
        }
    }

    private fun formatWordTableAsMarkdown(table: XWPFTable): String {
        val rows = table.rows.map { row ->
            row.tableCells.map { cell -> cell.text.orEmpty().trim().replace("\n", " ").replace("|", "\\|") }
        }.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }.coerceAtLeast(1)
        val normalized = rows.map { row -> List(colCount) { c -> row.getOrElse(c) { "" } } }
        return buildString {
            appendLine("| " + normalized.first().joinToString(" | ") + " |")
            appendLine("| " + List(colCount) { "---" }.joinToString(" | ") + " |")
            normalized.drop(1).forEach { r ->
                appendLine("| " + r.joinToString(" | ") + " |")
            }
        }.trim()
    }

    companion object {
        private const val TARGET_DOCX_PAGE_CHARS = 2_200
        private const val MIN_CHARS_BEFORE_HEADING_BREAK = 500
    }
}

@Service
class DocumentExtractionService(
    extractors: List<DocumentTextExtractor>
) {
    private val extractorsByFormat: Map<DocumentSourceFormat, DocumentTextExtractor> =
        extractors.associateBy { it.format }

    fun extractPages(filePath: String, format: DocumentSourceFormat): PdfExtractionResult {
        val extractor = extractorsByFormat[format]
            ?: throw BusinessException(
                ErrorCode.UNSUPPORTED_FILE_TYPE,
                "No text extractor registered for format $format"
            )
        return extractor.extract(filePath)
    }
}
