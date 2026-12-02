package com.studymind.backend.chat.dto

import java.util.UUID

data class MessageSourceResponse(
    val id: UUID,
    val documentId: UUID?,
    val documentName: String,
    val qdrantPointId: UUID,
    val pageNumber: Int,
    val excerpt: String,
    val relevanceScore: Double,
    val processingVersion: Int,
    val sourceOrder: Int
)
