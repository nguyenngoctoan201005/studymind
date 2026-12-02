package com.studymind.backend.ai.model

import java.util.UUID

data class RetrievedChunk(
    val pointId: UUID,
    val chunkId: String,
    val documentId: UUID,
    val userId: UUID,
    val pageNumber: Int,
    val chunkIndex: Int,
    val processingVersion: Int,
    val content: String,
    val score: Double
)
