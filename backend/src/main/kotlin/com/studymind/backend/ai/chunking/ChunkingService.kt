package com.studymind.backend.ai.chunking

import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.document.service.ExtractedPage
import org.springframework.stereotype.Service
import java.util.UUID
import kotlin.math.ceil

@Service
class ChunkingService(
    private val processingProperties: DocumentProcessingProperties
) {
    fun chunkPages(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        pages: List<ExtractedPage>
    ): List<DocumentChunk> {
        val targetTokens = processingProperties.chunkSizeTokens
        val overlapTokens = processingProperties.chunkOverlapTokens
        val maxChars = processingProperties.maxChunkCharacters
        val maxChunks = processingProperties.maxChunksPerDocument

        require(overlapTokens in 0 until targetTokens) {
            "chunkOverlapTokens ($overlapTokens) must be >= 0 and < chunkSizeTokens ($targetTokens)"
        }

        val result = mutableListOf<DocumentChunk>()
        var globalChunkIndex = 0

        for (page in pages) {
            if (page.text.isBlank()) continue

            val pageChunkTexts = splitSinglePage(
                pageText = page.text,
                targetTokens = targetTokens,
                overlapTokens = overlapTokens,
                maxChars = maxChars
            )

            for (chunkText in pageChunkTexts) {
                val trimmed = chunkText.trim()
                if (trimmed.isEmpty()) continue

                if (result.size >= maxChunks) {
                    throw BusinessException(
                        errorCode = ErrorCode.PDF_EXTRACTION_ERROR,
                        message = "Document exceeds maximum supported limit of $maxChunks chunks"
                    )
                }

                val chunkIndex = globalChunkIndex++
                result.add(
                    DocumentChunk(
                        pointId = DocumentChunk.deterministicPointId(
                            documentId = documentId,
                            processingVersion = processingVersion,
                            pageNumber = page.pageNumber,
                            chunkIndex = chunkIndex
                        ),
                        chunkId = DocumentChunk.buildChunkId(
                            documentId = documentId,
                            processingVersion = processingVersion,
                            pageNumber = page.pageNumber,
                            chunkIndex = chunkIndex
                        ),
                        documentId = documentId,
                        userId = userId,
                        pageNumber = page.pageNumber,
                        chunkIndex = chunkIndex,
                        processingVersion = processingVersion,
                        content = trimmed,
                        estimatedTokens = estimateTokens(trimmed)
                    )
                )
            }
        }

        if (result.isEmpty()) {
            throw BusinessException(ErrorCode.PDF_EMPTY_CONTENT)
        }

        return result
    }

    fun estimateTokens(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        val words = WHITESPACE_REGEX.split(trimmed)
        var total = 0
        for (word in words) {
            if (word.isEmpty()) continue
            total += if (word.length <= LONG_WORD_THRESHOLD) {
                1
            } else {
                ceil(word.length.toDouble() / SUBWORD_CHAR_DIVISOR).toInt()
            }
        }
        return total.coerceAtLeast(1)
    }

    private fun splitSinglePage(
        pageText: String,
        targetTokens: Int,
        overlapTokens: Int,
        maxChars: Int
    ): List<String> {
        val units = buildAtomicUnits(pageText, targetTokens, maxChars)
        if (units.isEmpty()) return emptyList()

        val chunks = mutableListOf<String>()
        var startIdx = 0

        while (startIdx < units.size) {
            var endIdx = startIdx
            var currentTokens = 0
            var currentChars = 0

            while (endIdx < units.size) {
                val unit = units[endIdx]
                val separatorCost = if (endIdx > startIdx) unit.joinSeparator.length else 0
                val candidateTokens = currentTokens + unit.tokens
                val candidateChars = currentChars + separatorCost + unit.text.length

                if (endIdx > startIdx && (candidateTokens > targetTokens || candidateChars > maxChars)) {
                    break
                }

                currentTokens = candidateTokens
                currentChars = candidateChars
                endIdx++
            }

            if (endIdx == startIdx) {
                endIdx = startIdx + 1
            }

            chunks.add(joinUnits(units, startIdx, endIdx))

            if (endIdx >= units.size) {
                break
            }

            if (overlapTokens <= 0) {
                startIdx = endIdx
            } else {
                var backtrackIdx = endIdx
                var carriedTokens = 0
                var carriedChars = 0
                val maxOverlapChars = (maxChars * 2) / 3

                while (backtrackIdx - 1 > startIdx) {
                    val prev = units[backtrackIdx - 1]
                    val fitsOverlap = carriedTokens + prev.tokens <= overlapTokens
                    val allowSingleFallbackUnit = carriedTokens == 0 && prev.tokens <= (targetTokens / 2)
                    if (!fitsOverlap && !allowSingleFallbackUnit) break
                    if (carriedChars + prev.text.length + 1 > maxOverlapChars) break
                    carriedTokens += prev.tokens
                    carriedChars += prev.text.length + 1
                    backtrackIdx--
                    if (!fitsOverlap) break
                }

                startIdx = if (backtrackIdx > startIdx) backtrackIdx else endIdx
            }
        }

        return chunks
    }

    private data class TextUnit(
        val text: String,
        val tokens: Int,
        val joinSeparator: String
    )

    private fun buildAtomicUnits(
        pageText: String,
        targetTokens: Int,
        maxChars: Int
    ): List<TextUnit> {
        val units = mutableListOf<TextUnit>()
        val paragraphs = PARAGRAPH_SPLIT_REGEX.split(pageText.trim())
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        for ((pIdx, paragraph) in paragraphs.withIndex()) {
            val paragraphSep = if (pIdx == 0) "" else "\n\n"
            val pTokens = estimateTokens(paragraph)
            if (pTokens <= targetTokens && paragraph.length <= maxChars) {
                units.add(TextUnit(paragraph, pTokens, paragraphSep))
                continue
            }

            val sentences = SENTENCE_SPLIT_REGEX.split(paragraph)
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for ((sIdx, sentence) in sentences.withIndex()) {
                val sentenceSep = if (sIdx == 0) paragraphSep else " "
                val sTokens = estimateTokens(sentence)
                if (sTokens <= targetTokens && sentence.length <= maxChars) {
                    units.add(TextUnit(sentence, sTokens, sentenceSep))
                    continue
                }

                val wordSlices = splitByWords(sentence, targetTokens, maxChars)
                for ((wIdx, slice) in wordSlices.withIndex()) {
                    val wordSep = if (wIdx == 0) sentenceSep else " "
                    units.add(TextUnit(slice, estimateTokens(slice), wordSep))
                }
            }
        }

        return units
    }

    private fun splitByWords(
        text: String,
        maxTokens: Int,
        maxChars: Int
    ): List<String> {
        val rawWords = WHITESPACE_REGEX.split(text.trim()).filter { it.isNotEmpty() }
        val expandedWords = mutableListOf<String>()
        for (word in rawWords) {
            if (word.length <= maxChars) {
                expandedWords.add(word)
            } else {
                var offset = 0
                while (offset < word.length) {
                    val end = minOf(offset + maxChars, word.length)
                    expandedWords.add(word.substring(offset, end))
                    offset = end
                }
            }
        }

        val subUnitTargetTokens = (maxTokens / 4).coerceAtLeast(10)
        val slices = mutableListOf<String>()
        val current = StringBuilder()
        var currentTokens = 0

        for (word in expandedWords) {
            val wordTokens = estimateTokens(word)
            val separator = if (current.isEmpty()) 0 else 1
            if (current.isNotEmpty() && (currentTokens + wordTokens > subUnitTargetTokens || current.length + separator + word.length > maxChars)) {
                slices.add(current.toString())
                current.setLength(0)
                currentTokens = 0
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
            currentTokens += wordTokens
        }

        if (current.isNotEmpty()) {
            slices.add(current.toString())
        }

        return slices
    }

    private fun joinUnits(units: List<TextUnit>, startIdx: Int, endIdx: Int): String {
        val sb = StringBuilder()
        for (i in startIdx until endIdx) {
            if (i > startIdx) {
                val sep = units[i].joinSeparator.ifEmpty { " " }
                sb.append(sep)
            }
            sb.append(units[i].text)
        }
        return sb.toString()
    }

    companion object {
        private const val LONG_WORD_THRESHOLD = 12
        private const val SUBWORD_CHAR_DIVISOR = 6.0
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val PARAGRAPH_SPLIT_REGEX = Regex("\\n\\s*\\n+")
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?…])\\s+|\\n+")
    }
}
