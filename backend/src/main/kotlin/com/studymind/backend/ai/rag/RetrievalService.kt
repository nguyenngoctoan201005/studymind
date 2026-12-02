package com.studymind.backend.ai.rag

import com.studymind.backend.ai.config.RagProperties
import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.ai.vectorstore.DocumentVectorScope
import com.studymind.backend.ai.vectorstore.VectorStoreService
import org.springframework.stereotype.Service
import java.util.UUID

data class DocumentSearchScope(
    val documentId: UUID,
    val documentTitle: String,
    val processingVersion: Int
)

@Service
class RetrievalService(
    private val embeddingService: EmbeddingService,
    private val vectorStoreService: VectorStoreService,
    private val ragProperties: RagProperties
) {
    fun retrieveRelevantChunks(
        question: String,
        userId: UUID,
        scopes: List<DocumentSearchScope>
    ): List<RetrievedChunk> {
        if (scopes.isEmpty()) return emptyList()

        val vectors = embeddingService.embedTexts(listOf(question))
        val queryVector = vectors.firstOrNull() ?: return emptyList()

        val vectorScopes = scopes.map { DocumentVectorScope(it.documentId, it.processingVersion) }
        val allowedVersionByDocId = scopes.associate { it.documentId to it.processingVersion }

        val rawMatches = vectorStoreService.searchMultiDocumentChunks(
            queryVector = queryVector,
            userId = userId,
            documentScopes = vectorScopes,
            topK = ragProperties.topK,
            similarityThreshold = ragProperties.similarityThreshold
        )

        if (rawMatches.isEmpty()) return emptyList()

        val sortedUnique = rawMatches
            .filter { chunk ->
                val expectedVersion = allowedVersionByDocId[chunk.documentId]
                chunk.userId == userId &&
                    expectedVersion != null &&
                    chunk.processingVersion == expectedVersion &&
                    chunk.score >= ragProperties.similarityThreshold &&
                    chunk.content.isNotBlank()
            }
            .sortedWith(
                compareByDescending<RetrievedChunk> { it.score }
                    .thenBy { it.documentId.toString() }
                    .thenBy { it.chunkIndex }
            )
            .distinctBy { it.pointId }
            .take(ragProperties.topK)

        val selected = mutableListOf<RetrievedChunk>()
        var cumulativeChars = 0
        val maxContextChars = ragProperties.maxContextCharacters

        for (chunk in sortedUnique) {
            if (selected.isNotEmpty() && cumulativeChars + chunk.content.length > maxContextChars) {
                break
            }
            val boundedContent = if (chunk.content.length > maxContextChars) {
                chunk.content.substring(0, maxContextChars)
            } else {
                chunk.content
            }
            selected.add(chunk.copy(content = boundedContent))
            cumulativeChars += boundedContent.length
        }

        return selected
    }
}
