package com.studymind.backend.ai.model

import java.nio.charset.StandardCharsets
import java.util.UUID

data class DocumentChunk(
    val pointId: UUID,
    val chunkId: String,
    val documentId: UUID,
    val userId: UUID,
    val pageNumber: Int,
    val chunkIndex: Int,
    val processingVersion: Int,
    val content: String,
    val estimatedTokens: Int
) {
    companion object {
        fun buildChunkId(
            documentId: UUID,
            processingVersion: Int,
            pageNumber: Int,
            chunkIndex: Int
        ): String = "$documentId:v$processingVersion:p$pageNumber:c$chunkIndex"

        fun deterministicPointId(
            documentId: UUID,
            processingVersion: Int,
            pageNumber: Int,
            chunkIndex: Int
        ): UUID {
            val key = "studymind:chunk:$documentId:v$processingVersion:p$pageNumber:c$chunkIndex"
            return UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8))
        }
    }
}
