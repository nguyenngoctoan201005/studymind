package com.studymind.backend.ai.rag

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.llm.LlmGenerationOptions
import com.studymind.backend.ai.llm.LlmMessageRole
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.RagCitation
import com.studymind.backend.ai.model.RagResponse
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.config.OpenRouterProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.text.Normalizer
import java.util.UUID

@Service
class RagService(
    private val retrievalService: RetrievalService,
    private val promptBuilder: PromptBuilder,
    private val llmService: LlmService,
    private val ragProperties: RagProperties,
    private val openRouterProperties: OpenRouterProperties
) {
    private val log = LoggerFactory.getLogger(RagService::class.java)

    fun answerQuestion(
        question: String,
        userId: UUID,
        scopes: List<DocumentSearchScope>,
        recentHistory: List<ConversationHistoryTurn>
    ): RagResponse {
        val searchQuery = resolveSearchQuery(question, recentHistory)
        val expandedChunks = retrievalService.retrieveExpandedChunks(
            searchQuery = searchQuery,
            originalQuestion = question,
            userId = userId,
            scopes = scopes
        )

        if (expandedChunks.isEmpty()) {
            log.info(
                "No chunks passed similarity threshold for userId={} documentCount={}; returning safe fallback",
                userId,
                scopes.size
            )
            val fallbackModel = openRouterProperties.model.trim().ifEmpty { FALLBACK_MODEL_NAME }
            return RagResponse(
                answer = ragProperties.noContextFallbackAnswer,
                modelName = fallbackModel,
                citations = emptyList(),
                usedNoContextFallback = true
            )
        }

        val titlesByDocId = scopes.associate { it.documentId to it.documentTitle }
        val promptMessages = promptBuilder.buildExpandedRagMessages(
            question = question,
            documentTitlesById = titlesByDocId,
            expandedChunks = expandedChunks,
            recentHistory = recentHistory
        )

        val llmResult = llmService.generate(promptMessages)
        val primaryChunks = expandedChunks.map { it.primary }
        val (alignedAnswer, verifiedCitations) = alignAnswerAndCitations(
            rawAnswer = llmResult.content,
            titlesByDocId = titlesByDocId,
            chunks = primaryChunks
        )

        return RagResponse(
            answer = alignedAnswer,
            modelName = llmResult.modelName.take(MAX_MODEL_NAME_LENGTH),
            citations = verifiedCitations,
            usedNoContextFallback = false
        )
    }

    internal fun resolveSearchQuery(
        question: String,
        recentHistory: List<ConversationHistoryTurn>
    ): String {
        val trimmedQuestion = question.trim()
        if (!ragProperties.queryRewritingEnabled || recentHistory.isEmpty()) {
            return trimmedQuestion
        }
        if (!isContextDependentFollowUp(trimmedQuestion)) {
            return trimmedQuestion
        }

        val rewriteMessages = promptBuilder.buildQueryRewriteMessages(trimmedQuestion, recentHistory)
        return try {
            val rewritten = llmService.generate(
                messages = rewriteMessages,
                options = LlmGenerationOptions(maxTokens = QUERY_REWRITE_MAX_TOKENS, temperature = 0.0)
            ).content
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.trim('"', '\'', '“', '”')
                ?.trim()
                .orEmpty()

            if (rewritten.length in MIN_REWRITTEN_QUERY_CHARS..MAX_REWRITTEN_QUERY_CHARS) {
                log.debug("Rewrote follow-up RAG query: '{}' -> '{}'", trimmedQuestion, rewritten)
                rewritten
            } else {
                buildHeuristicFollowUpQuery(trimmedQuestion, recentHistory)
            }
        } catch (ex: Exception) {
            log.warn(
                "Query rewriting failed ({}); falling back to heuristic contextual query",
                ex.javaClass.simpleName
            )
            buildHeuristicFollowUpQuery(trimmedQuestion, recentHistory)
        }
    }

    internal fun isContextDependentFollowUp(question: String): Boolean {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return false
        val folded = foldToAscii(trimmed)
        val wordCount = WHITESPACE_REGEX.split(folded).count { it.isNotBlank() }

        if (FOLLOW_UP_CUE_PATTERNS.any { it.containsMatchIn(folded) }) {
            return true
        }
        // Very short follow-ups (e.g. "ví dụ?", "còn bước 2?", "why?") usually rely on previous turns.
        return wordCount <= 4
    }

    private fun buildHeuristicFollowUpQuery(
        question: String,
        recentHistory: List<ConversationHistoryTurn>
    ): String {
        val lastUserQuestion = recentHistory.lastOrNull { it.role == LlmMessageRole.USER }
            ?.content
            ?.trim()
            ?.take(200)
            .orEmpty()
        return if (lastUserQuestion.isNotBlank()) "$lastUserQuestion — $question" else question
    }

    internal fun alignAnswerAndCitations(
        rawAnswer: String,
        titlesByDocId: Map<UUID, String>,
        chunks: List<RetrievedChunk>
    ): Pair<String, List<RagCitation>> {
        if (chunks.isEmpty()) return rawAnswer to emptyList()

        val referencedIndices = extractReferencedSourceIndices(rawAnswer, chunks.size)
        if (referencedIndices.isEmpty()) {
            return rawAnswer to buildVerifiedCitations(titlesByDocId, chunks)
        }

        // Compact citations strictly to sources the LLM actually cited, and renumber inline [N] to match 1..K.
        val remap = LinkedHashMap<Int, Int>(referencedIndices.size)
        val selectedChunks = ArrayList<RetrievedChunk>(referencedIndices.size)
        for (originalOneBased in referencedIndices) {
            val newOneBased = remap.size + 1
            remap[originalOneBased] = newOneBased
            selectedChunks.add(chunks[originalOneBased - 1])
        }

        val remappedAnswer = remapInlineCitationsOutsideCode(rawAnswer, remap, chunks.size)
        val citations = buildVerifiedCitations(titlesByDocId, selectedChunks)
        return remappedAnswer to citations
    }

    private fun extractReferencedSourceIndices(answer: String, maxSourceIndex: Int): List<Int> {
        val orderedUnique = LinkedHashSet<Int>()
        for (segment in splitMarkdownCodeSegments(answer)) {
            if (segment.isCode) continue
            for (match in INLINE_CITATION_REGEX.findAll(segment.text)) {
                val numbers = parseCitationNumbers(match.groupValues[1])
                for (num in numbers) {
                    if (num in 1..maxSourceIndex) {
                        orderedUnique.add(num)
                    }
                }
            }
        }
        return orderedUnique.toList()
    }

    private fun remapInlineCitationsOutsideCode(
        answer: String,
        remap: Map<Int, Int>,
        maxSourceIndex: Int
    ): String = buildString(answer.length) {
        for (segment in splitMarkdownCodeSegments(answer)) {
            if (segment.isCode) {
                append(segment.text)
                continue
            }
            val replaced = INLINE_CITATION_REGEX.replace(segment.text) { match ->
                val rawGroup = match.groupValues[1]
                val parsed = parseCitationNumbers(rawGroup)
                val validMapped = parsed
                    .filter { it in 1..maxSourceIndex }
                    .mapNotNull { remap[it] }
                    .distinct()
                if (validMapped.isEmpty()) {
                    match.value
                } else {
                    validMapped.joinToString(separator = "") { "[$it]" }
                }
            }
            append(replaced)
        }
    }

    private fun parseCitationNumbers(rawList: String): List<Int> =
        rawList.split(',', ';')
            .mapNotNull { part ->
                part.trim()
                    .removePrefix("Nguồn")
                    .removePrefix("nguồn")
                    .removePrefix("Source")
                    .removePrefix("source")
                    .trim()
                    .toIntOrNull()
            }

    private data class TextSegment(val text: String, val isCode: Boolean)

    private fun splitMarkdownCodeSegments(text: String): List<TextSegment> {
        val segments = mutableListOf<TextSegment>()
        var lastIndex = 0
        for (match in MARKDOWN_CODE_REGEX.findAll(text)) {
            if (match.range.first > lastIndex) {
                segments.add(TextSegment(text.substring(lastIndex, match.range.first), isCode = false))
            }
            segments.add(TextSegment(match.value, isCode = true))
            lastIndex = match.range.last + 1
        }
        if (lastIndex < text.length) {
            segments.add(TextSegment(text.substring(lastIndex), isCode = false))
        }
        return segments
    }

    private fun buildVerifiedCitations(
        titlesByDocId: Map<UUID, String>,
        chunks: List<RetrievedChunk>
    ): List<RagCitation> {
        val maxExcerpt = ragProperties.maxExcerptCharacters

        return chunks.mapIndexed { idx, chunk ->
            val safeDocName = (titlesByDocId[chunk.documentId] ?: "Document")
                .trim()
                .take(MAX_DOC_NAME_LENGTH)
                .ifEmpty { "Document" }
            val cleanExcerpt = chunk.content.trim().let { text ->
                if (text.length <= maxExcerpt) text else "${text.substring(0, maxExcerpt - 1).trimEnd()}…"
            }
            RagCitation(
                documentId = chunk.documentId,
                documentName = safeDocName,
                qdrantPointId = chunk.pointId,
                pageNumber = chunk.pageNumber.coerceAtLeast(1),
                excerpt = cleanExcerpt.ifBlank { safeDocName },
                relevanceScore = chunk.score.coerceIn(-1.0, 1.0),
                processingVersion = chunk.processingVersion.coerceAtLeast(1),
                sourceOrder = idx + 1
            )
        }
    }

    private fun foldToAscii(input: String): String {
        val nfd = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(nfd, "").replace('đ', 'd')
    }

    companion object {
        private const val FALLBACK_MODEL_NAME = "studymind-rag-guard"
        private const val MAX_MODEL_NAME_LENGTH = 150
        private const val MAX_DOC_NAME_LENGTH = 255
        private const val QUERY_REWRITE_MAX_TOKENS = 512
        private const val MIN_REWRITTEN_QUERY_CHARS = 3
        private const val MAX_REWRITTEN_QUERY_CHARS = 400

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val MARKDOWN_CODE_REGEX = Regex("```[\\s\\S]*?```|`[^`\\n]+`")
        private val INLINE_CITATION_REGEX = Regex(
            "(?<![\\p{L}\\p{N}_`])\\[(?:(?:Nguồn|nguồn|Source|source)\\s+)?(\\d+(?:\\s*[,;]\\s*(?:(?:Nguồn|nguồn|Source|source)\\s+)?\\d+)*)\\](?!\\()"
        )

        private val FOLLOW_UP_CUE_PATTERNS = listOf(
            Regex("\\b(no|chung|cai nay|cai do|phan nay|phan tren|doan tren|o tren|vua roi|vua neu|nhu vay|the con|con ve|tiep tuc)\\b"),
            Regex("\\b(giai thich them|noi ro hon|chi tiet hon|cho vi du|vi du minh hoa|uu nhuoc diem cua no|do phuc tap cua no)\\b"),
            Regex("\\b(it|its|they|them|their|this|that|these|those|above|previous|elaborate|more details?|give an example|what about|how about)\\b")
        )
    }
}
