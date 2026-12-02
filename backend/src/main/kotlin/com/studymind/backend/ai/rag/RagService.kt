package com.studymind.backend.ai.rag

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.llm.LlmService
import com.studymind.backend.ai.model.RagCitation
import com.studymind.backend.ai.model.RagResponse
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.config.OpenRouterProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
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
        val retrievedChunks = retrievalService.retrieveRelevantChunks(
            question = question,
            userId = userId,
            scopes = scopes
        )

        if (retrievedChunks.isEmpty()) {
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
        val promptMessages = promptBuilder.buildRagMessages(
            question = question,
            documentTitlesById = titlesByDocId,
            retrievedChunks = retrievedChunks,
            recentHistory = recentHistory
        )

        val llmResult = llmService.generate(promptMessages)
        val verifiedCitations = buildVerifiedCitations(titlesByDocId, retrievedChunks)

        return RagResponse(
            answer = llmResult.content,
            modelName = llmResult.modelName.take(MAX_MODEL_NAME_LENGTH),
            citations = verifiedCitations,
            usedNoContextFallback = false
        )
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

    companion object {
        private const val FALLBACK_MODEL_NAME = "studymind-rag-guard"
        private const val MAX_MODEL_NAME_LENGTH = 150
        private const val MAX_DOC_NAME_LENGTH = 255
    }
}
