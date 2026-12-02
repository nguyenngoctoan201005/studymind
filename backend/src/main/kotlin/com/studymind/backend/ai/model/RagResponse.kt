package com.studymind.backend.ai.model

import java.util.UUID

data class RagCitation(
    val documentId: UUID,
    val documentName: String,
    val qdrantPointId: UUID,
    val pageNumber: Int,
    val excerpt: String,
    val relevanceScore: Double,
    val processingVersion: Int,
    val sourceOrder: Int
)

data class RagResponse(
    val answer: String,
    val modelName: String,
    val citations: List<RagCitation>,
    val usedNoContextFallback: Boolean = false
)
