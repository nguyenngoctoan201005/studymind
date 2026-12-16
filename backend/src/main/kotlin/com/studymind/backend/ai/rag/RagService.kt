package com.studymind.backend.ai.rag

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.llm.LlmGenerationOptions
import com.studymind.backend.ai.llm.LlmMessageRole
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.RagCitation
import com.studymind.backend.ai.model.RagResponse
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.chat.enums.StudyMode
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
        recentHistory: List<ConversationHistoryTurn>,
        studyMode: StudyMode = StudyMode.QA
    ): RagResponse {
        val searchQuery = resolveSearchQuery(question, recentHistory, studyMode)
        val expandedChunks = retrievalService.retrieveExpandedChunks(
            searchQuery = searchQuery,
            originalQuestion = question,
            userId = userId,
            scopes = scopes,
            allowOverviewFallback = studyMode == StudyMode.EXAM_DRILL || studyMode == StudyMode.SOCRATIC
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
            recentHistory = recentHistory,
            studyMode = studyMode
        )

        val llmResult = llmService.generate(promptMessages)
        val primaryChunks = expandedChunks.map { it.primary }
        val (alignedAnswer, verifiedCitations) = alignAnswerAndCitations(
            rawAnswer = llmResult.content,
            titlesByDocId = titlesByDocId,
            chunks = primaryChunks,
            queryForExcerpt = searchQuery
        )

        return RagResponse(
            answer = alignedAnswer,
            modelName = llmResult.modelName.take(MAX_MODEL_NAME_LENGTH),
            citations = verifiedCitations,
            usedNoContextFallback = false
        )
    }

    fun streamAnswerQuestion(
        question: String,
        userId: UUID,
        scopes: List<DocumentSearchScope>,
        recentHistory: List<ConversationHistoryTurn>,
        studyMode: StudyMode = StudyMode.QA,
        onStatus: (stage: String, message: String) -> Unit = { _, _ -> },
        onCandidateSources: (List<RagCitation>) -> Unit = {},
        onDelta: (String) -> Unit = {}
    ): RagResponse {
        onStatus("RETRIEVING", "Đang tìm đoạn tài liệu liên quan...")
        val searchQuery = resolveSearchQuery(question, recentHistory, studyMode)
        val expandedChunks = retrievalService.retrieveExpandedChunks(
            searchQuery = searchQuery,
            originalQuestion = question,
            userId = userId,
            scopes = scopes,
            allowOverviewFallback = studyMode == StudyMode.EXAM_DRILL || studyMode == StudyMode.SOCRATIC
        )

        if (expandedChunks.isEmpty()) {
            log.info(
                "No chunks passed similarity threshold (stream) for userId={} documentCount={}; returning safe fallback",
                userId,
                scopes.size
            )
            val fallbackModel = openRouterProperties.model.trim().ifEmpty { FALLBACK_MODEL_NAME }
            val fallbackAnswer = ragProperties.noContextFallbackAnswer
            onDelta(fallbackAnswer)
            return RagResponse(
                answer = fallbackAnswer,
                modelName = fallbackModel,
                citations = emptyList(),
                usedNoContextFallback = true
            )
        }

        val titlesByDocId = scopes.associate { it.documentId to it.documentTitle }
        val primaryChunks = expandedChunks.map { it.primary }
        val candidateCitations = buildVerifiedCitations(titlesByDocId, primaryChunks, searchQuery)
        onCandidateSources(candidateCitations)

        onStatus("GENERATING", "Đang tổng hợp câu trả lời...")
        val promptMessages = promptBuilder.buildExpandedRagMessages(
            question = question,
            documentTitlesById = titlesByDocId,
            expandedChunks = expandedChunks,
            recentHistory = recentHistory,
            studyMode = studyMode
        )

        val llmResult = llmService.streamGenerate(promptMessages) { delta ->
            onDelta(delta)
        }

        val (alignedAnswer, verifiedCitations) = alignAnswerAndCitations(
            rawAnswer = llmResult.content,
            titlesByDocId = titlesByDocId,
            chunks = primaryChunks,
            queryForExcerpt = searchQuery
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
        recentHistory: List<ConversationHistoryTurn>,
        studyMode: StudyMode = StudyMode.QA
    ): String {
        val trimmedQuestion = question.trim()

        // In EXAM_DRILL or SOCRATIC mode, when the student replies to the assistant's previous question,
        // anchor Qdrant retrieval on the assistant's question + student's answer so the exact grading
        // reference chunks are always retrieved (even if the student answered briefly, wrongly, or said "I don't know").
        if (promptBuilder.isExamDrillGradingTurn(studyMode, trimmedQuestion, recentHistory) ||
            promptBuilder.isSocraticFollowUpTurn(studyMode, trimmedQuestion, recentHistory)
        ) {
            val lastAssistant = recentHistory.lastOrNull { it.role == LlmMessageRole.ASSISTANT }
            if (lastAssistant != null) {
                val questionSnippet = promptBuilder.extractLastQuestionSnippet(lastAssistant.content)
                if (questionSnippet.isNotBlank()) {
                    return "$questionSnippet — $trimmedQuestion".take(MAX_REWRITTEN_QUERY_CHARS)
                }
            }
        }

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
        chunks: List<RetrievedChunk>,
        queryForExcerpt: String = ""
    ): Pair<String, List<RagCitation>> {
        if (chunks.isEmpty()) return rawAnswer to emptyList()

        val referencedIndices = extractReferencedSourceIndices(rawAnswer, chunks.size)
        if (referencedIndices.isEmpty()) {
            if (isInsufficientContextAnswer(rawAnswer)) {
                return rawAnswer to emptyList()
            }
            return rawAnswer to buildVerifiedCitations(titlesByDocId, chunks, queryForExcerpt)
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
        val citations = buildVerifiedCitations(titlesByDocId, selectedChunks, queryForExcerpt)
        return remappedAnswer to citations
    }

    internal fun isInsufficientContextAnswer(answer: String): Boolean =
        Companion.isInsufficientContextAnswer(answer)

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
        chunks: List<RetrievedChunk>,
        queryForExcerpt: String = ""
    ): List<RagCitation> {
        val maxExcerpt = ragProperties.maxExcerptCharacters

        return chunks.mapIndexed { idx, chunk ->
            val safeDocName = (titlesByDocId[chunk.documentId] ?: "Document")
                .trim()
                .take(MAX_DOC_NAME_LENGTH)
                .ifEmpty { "Document" }
            val cleanExcerpt = extractBestExcerpt(
                content = chunk.content.trim(),
                query = queryForExcerpt,
                maxExcerpt = maxExcerpt
            )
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

    internal fun extractBestExcerpt(
        content: String,
        query: String,
        maxExcerpt: Int
    ): String {
        if (content.length <= maxExcerpt) return content
        if (query.isBlank()) {
            return "${content.substring(0, maxExcerpt - 1).trimEnd()}…"
        }

        val queryTokens = TOKEN_SPLIT_REGEX.split(foldToAscii(query))
            .filter { it.length >= 2 && it !in EXCERPT_STOP_WORDS }
            .distinct()
        if (queryTokens.isEmpty()) {
            return "${content.substring(0, maxExcerpt - 1).trimEnd()}…"
        }

        // Map each character index in folded content back to original content safely (same length for Vietnamese NFC
        // after NFD stripping? Not always 1:1 with combining marks, so track per-char mapping accurately).
        val foldedChars = StringBuilder(content.length)
        val origIndexMap = IntArray(content.length)
        var outLen = 0
        for (i in content.indices) {
            val base = foldSingleCharToAscii(content[i])
            if (base != null) {
                foldedChars.append(base)
                origIndexMap[outLen] = i
                outLen++
            }
        }
        val foldedContent = foldedChars.toString()

        // Find all hit positions (in folded coordinates) for query tokens
        val hits = mutableListOf<Pair<Int, String>>()
        for (token in queryTokens) {
            var searchFrom = 0
            while (searchFrom < foldedContent.length) {
                val found = foldedContent.indexOf(token, searchFrom)
                if (found < 0) break
                hits.add(found to token)
                searchFrom = found + token.length
            }
        }

        if (hits.isEmpty()) {
            return "${content.substring(0, maxExcerpt - 1).trimEnd()}…"
        }

        // Pick window of ~maxExcerpt characters centered around the densest cluster of distinct query tokens.
        val windowBudget = (maxExcerpt - 2).coerceAtLeast(40)
        var bestOrigStart = 0
        var bestDistinctCount = 0
        var bestTotalCount = 0

        for ((hitFoldedPos, _) in hits) {
            val hitOrigPos = origIndexMap[hitFoldedPos.coerceAtMost(outLen - 1)]
            val candidateStart = (hitOrigPos - windowBudget / 3).coerceIn(0, (content.length - windowBudget).coerceAtLeast(0))
            val candidateEnd = (candidateStart + windowBudget).coerceAtMost(content.length)

            val matchedTokens = HashSet<String>()
            var totalInWindow = 0
            for ((pos, tok) in hits) {
                val origPos = origIndexMap[pos.coerceAtMost(outLen - 1)]
                if (origPos in candidateStart until candidateEnd) {
                    matchedTokens.add(tok)
                    totalInWindow++
                }
            }
            if (matchedTokens.size > bestDistinctCount ||
                (matchedTokens.size == bestDistinctCount && totalInWindow > bestTotalCount)
            ) {
                bestDistinctCount = matchedTokens.size
                bestTotalCount = totalInWindow
                bestOrigStart = candidateStart
            }
        }

        // Snap start forward to a clean word boundary if we cut mid-word.
        var start = bestOrigStart
        if (start > 0) {
            val spaceIdx = content.indexOf(' ', start)
            if (spaceIdx in start until (start + 25).coerceAtMost(content.length)) {
                start = spaceIdx + 1
            }
        }
        val prefix = if (start > 0) "…" else ""
        val available = (maxExcerpt - prefix.length - 1).coerceAtLeast(20)
        val rawEnd = (start + available).coerceAtMost(content.length)
        val suffix = if (rawEnd < content.length) "…" else ""

        var end = rawEnd
        if (end < content.length) {
            val lastSpace = content.lastIndexOf(' ', end)
            if (lastSpace > start + available / 2) {
                end = lastSpace
            }
        }

        val slice = content.substring(start, end).trim()
        return "$prefix$slice$suffix"
    }

    private fun foldSingleCharToAscii(ch: Char): Char? {
        if (ch == 'đ' || ch == 'Đ') return 'd'
        val nfd = Normalizer.normalize(ch.lowercase(), Normalizer.Form.NFD)
        return nfd.firstOrNull { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
    }

    private fun foldToAscii(input: String): String = Companion.foldToAscii(input)

    companion object {
        private const val FALLBACK_MODEL_NAME = "studymind-rag-guard"

        internal fun isInsufficientContextAnswer(answer: String): Boolean {
            val trimmed = answer.trim()
            if (trimmed.isEmpty() || trimmed.length > MAX_REFUSAL_ANSWER_CHARS) return false
            val folded = foldToAscii(trimmed)
            return REFUSAL_PATTERNS.any { it.containsMatchIn(folded) }
        }

        private fun foldToAscii(input: String): String {
            val nfd = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
            return DIACRITICS_REGEX.replace(nfd, "").replace('đ', 'd')
        }
        private const val MAX_MODEL_NAME_LENGTH = 150
        private const val MAX_DOC_NAME_LENGTH = 255
        private const val QUERY_REWRITE_MAX_TOKENS = 512
        private const val MIN_REWRITTEN_QUERY_CHARS = 3
        private const val MAX_REWRITTEN_QUERY_CHARS = 400
        private const val MAX_REFUSAL_ANSWER_CHARS = 360

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9_]+")
        private val MARKDOWN_CODE_REGEX = Regex("```[\\s\\S]*?```|`[^`\\n]+`")
        private val INLINE_CITATION_REGEX = Regex(
            "(?<![\\p{L}\\p{N}_`])\\[(?:(?:Nguồn|nguồn|Source|source)\\s+)?(\\d+(?:\\s*[,;]\\s*(?:(?:Nguồn|nguồn|Source|source)\\s+)?\\d+)*)\\](?!\\()"
        )

        private val REFUSAL_PATTERNS = listOf(
            Regex("\\b(tai lieu|van ban|ngu canh).{0,30}(khong cung cap|khong co thong tin|khong de cap|khong chua|chua de cap)\\b"),
            Regex("\\b(khong cung cap du thong tin|khong co du thong tin|khong tim thay thong tin)\\b"),
            Regex("\\b(does not (provide|contain|mention)|do not (provide|contain|mention)|no information (available|provided|in the document)|not mentioned in the (provided )?document)\\b")
        )

        private val EXCERPT_STOP_WORDS = setOf(
            "la", "gi", "cua", "va", "cac", "nhung", "mot", "trong", "cho", "voi", "den", "tu",
            "nhu", "the", "nao", "sao", "tai", "vi", "hay", "hoac", "thi", "duoc", "khong", "co",
            "nay", "do", "tren", "duoi", "ve", "khi", "neu", "de", "theo", "the", "and", "for",
            "with", "that", "this", "from", "are", "was", "what", "when", "where", "which", "how"
        )

        private val FOLLOW_UP_CUE_PATTERNS = listOf(
            Regex("\\b(no|chung|cai nay|cai do|phan nay|phan tren|doan tren|o tren|vua roi|vua neu|nhu vay|the con|con ve|tiep tuc)\\b"),
            Regex("\\b(giai thich them|noi ro hon|chi tiet hon|cho vi du|vi du minh hoa|uu nhuoc diem cua no|do phuc tap cua no)\\b"),
            Regex("\\b(it|its|they|them|their|this|that|these|those|above|previous|elaborate|more details?|give an example|what about|how about)\\b")
        )
    }
}
