package com.studymind.backend.ai.rag

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.text.Normalizer
import java.util.UUID
import kotlin.math.ln

data class DocumentSearchScope(
    val documentId: UUID,
    val documentTitle: String,
    val processingVersion: Int
)

data class ExpandedRetrievedChunk(
    val primary: RetrievedChunk,
    val beforeNeighbor: DocumentChunk? = null,
    val afterNeighbor: DocumentChunk? = null
)

@Service
class RetrievalService(
    private val embeddingService: EmbeddingService,
    private val vectorStoreService: VectorStoreService,
    private val ragProperties: RagProperties
) {
    private val log = LoggerFactory.getLogger(RetrievalService::class.java)

    fun retrieveRelevantChunks(
        question: String,
        userId: UUID,
        scopes: List<DocumentSearchScope>
    ): List<RetrievedChunk> =
        retrieveExpandedChunks(
            searchQuery = question,
            originalQuestion = question,
            userId = userId,
            scopes = scopes
        ).map { it.primary }

    fun retrieveExpandedChunks(
        searchQuery: String,
        originalQuestion: String,
        userId: UUID,
        scopes: List<DocumentSearchScope>,
        allowOverviewFallback: Boolean = false
    ): List<ExpandedRetrievedChunk> {
        if (scopes.isEmpty()) return emptyList()

        val effectiveQuery = searchQuery.trim().ifEmpty { originalQuestion.trim() }
        val vectors = embeddingService.embedTexts(listOf(effectiveQuery))
        val queryVector = vectors.firstOrNull() ?: return emptyList()

        val vectorScopes = scopes.map { DocumentVectorScope(it.documentId, it.processingVersion) }
        val allowedVersionByDocId = scopes.associate { it.documentId to it.processingVersion }
        val candidateLimit = maxOf(ragProperties.candidateTopK, ragProperties.topK)

        val rawMatches = vectorStoreService.searchMultiDocumentChunks(
            queryVector = queryVector,
            userId = userId,
            documentScopes = vectorScopes,
            topK = candidateLimit,
            similarityThreshold = ragProperties.similarityThreshold
        ).toMutableList()

        // Multi-document balanced probing: if a scoped document was completely drowned out in global top-K,
        // probe it with the already-computed queryVector (zero extra embedding calls).
        if (scopes.size in 2..MAX_BALANCED_PROBE_DOCS) {
            val matchedDocIds = rawMatches.map { it.documentId }.toSet()
            val missingScopes = scopes.filter { it.documentId !in matchedDocIds }
            for (missing in missingScopes) {
                val perDocMatches = vectorStoreService.searchMultiDocumentChunks(
                    queryVector = queryVector,
                    userId = userId,
                    documentScopes = listOf(DocumentVectorScope(missing.documentId, missing.processingVersion)),
                    topK = PER_DOC_PROBE_LIMIT,
                    similarityThreshold = ragProperties.similarityThreshold
                )
                rawMatches.addAll(perDocMatches)
            }
        }

        var validCandidates = rawMatches
            .filter { chunk ->
                val expectedVersion = allowedVersionByDocId[chunk.documentId]
                chunk.userId == userId &&
                    expectedVersion != null &&
                    chunk.processingVersion == expectedVersion &&
                    chunk.score >= ragProperties.similarityThreshold &&
                    chunk.content.isNotBlank()
            }
            .distinctBy { it.pointId }

        // Lexical-verified rescue: handles unaccented Vietnamese queries whose bge-m3 cosine score dips
        // slightly below similarityThreshold despite strong exact diacritic-folded keyword overlap.
        if (validCandidates.isEmpty() &&
            ragProperties.lexicalRescueThreshold < ragProperties.similarityThreshold &&
            tokenizeForLexical(effectiveQuery).distinct().size >= MIN_RESCUE_QUERY_TOKENS
        ) {
            val rescueThreshold = ragProperties.lexicalRescueThreshold
            val rescueMatches = vectorStoreService.searchMultiDocumentChunks(
                queryVector = queryVector,
                userId = userId,
                documentScopes = vectorScopes,
                topK = candidateLimit,
                similarityThreshold = rescueThreshold
            )
            validCandidates = rescueMatches
                .filter { chunk ->
                    val expectedVersion = allowedVersionByDocId[chunk.documentId]
                    chunk.userId == userId &&
                        expectedVersion != null &&
                        chunk.processingVersion == expectedVersion &&
                        chunk.score >= rescueThreshold &&
                        chunk.content.isNotBlank() &&
                        computeLexicalScore(effectiveQuery, chunk.content) >= ragProperties.lexicalRescueMinScore
                }
                .distinctBy { it.pointId }

            if (validCandidates.isNotEmpty()) {
                log.info(
                    "Lexical-verified rescue recovered {} candidate(s) at threshold={} for userId={}",
                    validCandidates.size,
                    rescueThreshold,
                    userId
                )
            }
        }

        if (validCandidates.isEmpty()) {
            if (allowOverviewFallback || isBroadOverviewQuery(originalQuestion)) {
                return retrieveOverviewFallbackChunks(userId, scopes)
            }
            return emptyList()
        }

        val reranked = rerankHybrid(effectiveQuery, validCandidates)
        val topSelected = selectBalancedTopK(reranked, scopes.size, ragProperties.topK)

        val budgetedPrimaries = mutableListOf<RetrievedChunk>()
        var cumulativeChars = 0
        val maxContextChars = ragProperties.maxContextCharacters

        for (chunk in topSelected) {
            if (budgetedPrimaries.isNotEmpty() && cumulativeChars + chunk.content.length > maxContextChars) {
                break
            }
            val boundedContent = if (chunk.content.length > maxContextChars) {
                chunk.content.substring(0, maxContextChars)
            } else {
                chunk.content
            }
            budgetedPrimaries.add(chunk.copy(content = boundedContent))
            cumulativeChars += boundedContent.length
        }

        if (!ragProperties.neighborExpansionEnabled ||
            ragProperties.maxNeighborExpansionChunks <= 0 ||
            budgetedPrimaries.isEmpty()
        ) {
            return budgetedPrimaries.map { ExpandedRetrievedChunk(primary = it) }
        }

        return expandWithNeighbors(
            primaries = budgetedPrimaries,
            userId = userId,
            remainingBudgetChars = (maxContextChars - cumulativeChars).coerceAtLeast(0)
        )
    }

    internal fun isBroadOverviewQuery(question: String): Boolean {
        val folded = foldToAscii(question)
        return OVERVIEW_QUERY_PATTERNS.any { pattern -> pattern.containsMatchIn(folded) }
    }

    internal fun computeLexicalScore(query: String, content: String): Double {
        val queryTokens = tokenizeForLexical(query)
        if (queryTokens.isEmpty()) return 0.0

        val contentTokens = tokenizeForLexical(content)
        if (contentTokens.isEmpty()) return 0.0

        val contentFreq = HashMap<String, Int>(contentTokens.size)
        for (token in contentTokens) {
            contentFreq[token] = (contentFreq[token] ?: 0) + 1
        }

        val foldedContent = foldToAscii(content)
        var matchedWeight = 0.0
        var totalWeight = 0.0

        for (qToken in queryTokens.distinct()) {
            val isSpecificToken = qToken.any { it.isDigit() } || qToken.length >= 6
            val tokenWeight = if (isSpecificToken) 1.5 else 1.0
            totalWeight += tokenWeight

            val freq = contentFreq[qToken] ?: 0
            if (freq > 0) {
                // Smooth TF saturation in (0, 1]
                val tfBoost = (1.0 + ln(freq.toDouble())) / (1.0 + ln(freq.toDouble()) + 0.5)
                matchedWeight += tokenWeight * (0.7 + 0.3 * tfBoost)
            } else if (qToken.length >= 4 && foldedContent.contains(qToken)) {
                matchedWeight += tokenWeight * 0.65
            }
        }

        if (totalWeight <= 0.0) return 0.0
        return (matchedWeight / totalWeight).coerceIn(0.0, 1.0)
    }

    private fun rerankHybrid(
        query: String,
        candidates: List<RetrievedChunk>
    ): List<RetrievedChunk> {
        val lexicalWeight = ragProperties.lexicalWeight.coerceIn(0.0, 0.5)
        if (lexicalWeight <= 0.0 || candidates.size <= 1) {
            return candidates.sortedWith(
                compareByDescending<RetrievedChunk> { it.score }
                    .thenBy { it.documentId.toString() }
                    .thenBy { it.chunkIndex }
            )
        }

        val denseWeight = 1.0 - lexicalWeight
        return candidates
            .map { chunk ->
                val lexicalScore = computeLexicalScore(query, chunk.content)
                val hybridScore = denseWeight * chunk.score + lexicalWeight * lexicalScore
                chunk to hybridScore
            }
            .sortedWith(
                compareByDescending<Pair<RetrievedChunk, Double>> { it.second }
                    .thenByDescending { it.first.score }
                    .thenBy { it.first.documentId.toString() }
                    .thenBy { it.first.chunkIndex }
            )
            .map { it.first }
    }

    private fun selectBalancedTopK(
        reranked: List<RetrievedChunk>,
        scopeCount: Int,
        topK: Int
    ): List<RetrievedChunk> {
        if (scopeCount <= 1 || reranked.size <= topK) {
            return reranked.take(topK)
        }

        // Preserve overall top ordering while guaranteeing at least 1 chunk per matched document (up to topK).
        val selected = mutableListOf<RetrievedChunk>()
        val selectedIds = HashSet<UUID>(topK)

        val bestPerDoc = LinkedHashMap<UUID, RetrievedChunk>()
        for (chunk in reranked) {
            bestPerDoc.putIfAbsent(chunk.documentId, chunk)
        }

        if (bestPerDoc.size > 1) {
            val reserved = bestPerDoc.values.take(topK)
            for (chunk in reserved) {
                selected.add(chunk)
                selectedIds.add(chunk.pointId)
            }
        }

        for (chunk in reranked) {
            if (selected.size >= topK) break
            if (selectedIds.add(chunk.pointId)) {
                selected.add(chunk)
            }
        }

        // Keep final order aligned with reranked priority so citations[0] is still the strongest match.
        val orderMap = reranked.withIndex().associate { it.value.pointId to it.index }
        return selected.sortedBy { orderMap[it.pointId] ?: Int.MAX_VALUE }
    }

    private fun expandWithNeighbors(
        primaries: List<RetrievedChunk>,
        userId: UUID,
        remainingBudgetChars: Int
    ): List<ExpandedRetrievedChunk> {
        if (remainingBudgetChars < MIN_NEIGHBOR_BUDGET_CHARS) {
            return primaries.map { ExpandedRetrievedChunk(primary = it) }
        }

        val primaryKeys = primaries.map { Triple(it.documentId, it.processingVersion, it.chunkIndex) }.toSet()
        val expandTargets = primaries.take(ragProperties.maxNeighborExpansionChunks)

        // Group requested neighbor indexes per (documentId, processingVersion) for minimal Qdrant calls.
        val requestedByDoc = LinkedHashMap<Pair<UUID, Int>, MutableSet<Int>>()
        for (chunk in expandTargets) {
            val key = chunk.documentId to chunk.processingVersion
            val needed = requestedByDoc.getOrPut(key) { mutableSetOf() }
            val prevIdx = chunk.chunkIndex - 1
            val nextIdx = chunk.chunkIndex + 1
            if (prevIdx >= 0 && Triple(chunk.documentId, chunk.processingVersion, prevIdx) !in primaryKeys) {
                needed.add(prevIdx)
            }
            if (Triple(chunk.documentId, chunk.processingVersion, nextIdx) !in primaryKeys) {
                needed.add(nextIdx)
            }
        }

        val neighborLookup = HashMap<Triple<UUID, Int, Int>, DocumentChunk>()
        for ((docVersion, indexes) in requestedByDoc) {
            if (indexes.isEmpty()) continue
            val fetched = vectorStoreService.getChunksByIndexes(
                documentId = docVersion.first,
                userId = userId,
                processingVersion = docVersion.second,
                chunkIndexes = indexes
            )
            for (neighbor in fetched) {
                neighborLookup[Triple(neighbor.documentId, neighbor.processingVersion, neighbor.chunkIndex)] = neighbor
            }
        }

        if (neighborLookup.isEmpty()) {
            return primaries.map { ExpandedRetrievedChunk(primary = it) }
        }

        var budget = remainingBudgetChars
        val usedNeighborKeys = HashSet<Triple<UUID, Int, Int>>()

        return primaries.mapIndexed { idx, primary ->
            if (idx >= ragProperties.maxNeighborExpansionChunks || budget < MIN_NEIGHBOR_BUDGET_CHARS) {
                return@mapIndexed ExpandedRetrievedChunk(primary = primary)
            }

            val beforeKey = Triple(primary.documentId, primary.processingVersion, primary.chunkIndex - 1)
            val afterKey = Triple(primary.documentId, primary.processingVersion, primary.chunkIndex + 1)

            val before = neighborLookup[beforeKey]
                ?.takeIf { beforeKey !in usedNeighborKeys }
                ?.let { trimNeighborToBudget(it, minOf(budget, MAX_SINGLE_NEIGHBOR_CHARS), keepTail = true) }
                ?.also {
                    usedNeighborKeys.add(beforeKey)
                    budget -= it.content.length
                }

            val after = if (budget >= MIN_NEIGHBOR_BUDGET_CHARS) {
                neighborLookup[afterKey]
                    ?.takeIf { afterKey !in usedNeighborKeys }
                    ?.let { trimNeighborToBudget(it, minOf(budget, MAX_SINGLE_NEIGHBOR_CHARS), keepTail = false) }
                    ?.also {
                        usedNeighborKeys.add(afterKey)
                        budget -= it.content.length
                    }
            } else {
                null
            }

            ExpandedRetrievedChunk(
                primary = primary,
                beforeNeighbor = before,
                afterNeighbor = after
            )
        }
    }

    private fun trimNeighborToBudget(
        neighbor: DocumentChunk,
        maxChars: Int,
        keepTail: Boolean
    ): DocumentChunk? {
        val trimmed = neighbor.content.trim()
        if (trimmed.isEmpty() || maxChars < MIN_NEIGHBOR_BUDGET_CHARS) return null
        if (trimmed.length <= maxChars) return neighbor.copy(content = trimmed)
        val clipped = if (keepTail) {
            "…${trimmed.takeLast(maxChars - 1).trimStart()}"
        } else {
            "${trimmed.take(maxChars - 1).trimEnd()}…"
        }
        return neighbor.copy(content = clipped)
    }

    private fun retrieveOverviewFallbackChunks(
        userId: UUID,
        scopes: List<DocumentSearchScope>
    ): List<ExpandedRetrievedChunk> {
        val perDocQuota = (ragProperties.topK / scopes.size).coerceAtLeast(1).coerceAtMost(4)
        val collected = mutableListOf<RetrievedChunk>()

        for (scope in scopes) {
            val ordered = vectorStoreService.getDocumentChunksOrdered(
                documentId = scope.documentId,
                userId = userId,
                processingVersion = scope.processingVersion,
                maxChunks = perDocQuota
            )
            for (chunk in ordered) {
                collected.add(
                    RetrievedChunk(
                        pointId = chunk.pointId,
                        chunkId = chunk.chunkId,
                        documentId = chunk.documentId,
                        userId = chunk.userId,
                        pageNumber = chunk.pageNumber,
                        chunkIndex = chunk.chunkIndex,
                        processingVersion = chunk.processingVersion,
                        content = chunk.content,
                        score = OVERVIEW_FALLBACK_SCORE
                    )
                )
            }
        }

        if (collected.isEmpty()) return emptyList()

        log.info(
            "Using overview fallback retrieval for userId={} scopeCount={} chunks={}",
            userId,
            scopes.size,
            collected.size
        )

        val result = mutableListOf<ExpandedRetrievedChunk>()
        var cumulativeChars = 0
        val maxChars = ragProperties.maxContextCharacters
        for (chunk in collected.take(ragProperties.topK)) {
            if (result.isNotEmpty() && cumulativeChars + chunk.content.length > maxChars) break
            val safeContent = chunk.content.take(maxChars)
            result.add(ExpandedRetrievedChunk(primary = chunk.copy(content = safeContent)))
            cumulativeChars += safeContent.length
        }
        return result
    }

    private fun tokenizeForLexical(text: String): List<String> {
        val folded = foldToAscii(text)
        return TOKEN_SPLIT_REGEX.split(folded)
            .map { it.trim() }
            .filter { token ->
                token.length >= 2 &&
                    token !in STOP_WORDS &&
                    token.any { it.isLetterOrDigit() }
            }
    }

    private fun foldToAscii(input: String): String {
        val nfd = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        val withoutMarks = DIACRITICS_REGEX.replace(nfd, "")
        return withoutMarks.replace('đ', 'd')
    }

    companion object {
        private const val MAX_BALANCED_PROBE_DOCS = 6
        private const val PER_DOC_PROBE_LIMIT = 3
        private const val MIN_RESCUE_QUERY_TOKENS = 2
        private const val MIN_NEIGHBOR_BUDGET_CHARS = 120
        private const val MAX_SINGLE_NEIGHBOR_CHARS = 900
        private const val OVERVIEW_FALLBACK_SCORE = 0.50

        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9_]+")

        private val OVERVIEW_QUERY_PATTERNS = listOf(
            Regex("\\b(tai lieu|file|giao trinh|bai giang|sach)\\s+(nay|tren)?\\s*(noi ve gi|viet ve gi|trinh bay gi|gom nhung gi|co gi)\\b"),
            Regex("\\b(tom tat|tong quan|muc luc|noi dung chinh|cac chuong|cac phan chinh|khai quat)\\b"),
            Regex("\\b(van dap|on thi|hoi toi|bat dau|kiem tra kien thuc)\\b"),
            Regex("\\b(what is this (document|file|pdf) about|overview|table of contents|main topics|summarize this|quiz me|ask me)\\b")
        )

        private val STOP_WORDS = setOf(
            // Vietnamese function words
            "la", "gi", "cua", "va", "cac", "nhung", "mot", "trong", "cho", "voi", "den", "tu",
            "nhu", "the", "nao", "sao", "tai", "vi", "hay", "hoac", "thi", "duoc", "khong", "co",
            "nay", "do", "kia", "tren", "duoi", "ve", "bang", "khi", "neu", "de", "boi", "theo",
            "toi", "ban", "minh", "giup", "giai", "thich", "neu", "cho", "biet", "bao", "nhieu",
            // English function words
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "what",
            "when", "where", "which", "who", "whom", "whose", "why", "how", "about", "into",
            "does", "did", "can", "could", "should", "would", "will", "have", "has", "had"
        )
    }
}
