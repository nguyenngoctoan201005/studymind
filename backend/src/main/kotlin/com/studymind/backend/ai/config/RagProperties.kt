package com.studymind.backend.ai.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "app.ai.rag")
class RagProperties(
    val topK: Int = 8,
    val candidateTopK: Int = 20,
    val similarityThreshold: Double = 0.35,
    val lexicalRescueThreshold: Double = 0.20,
    val lexicalRescueMinScore: Double = 0.45,
    val lexicalWeight: Double = 0.18,
    val queryRewritingEnabled: Boolean = true,
    val neighborExpansionEnabled: Boolean = true,
    val maxNeighborExpansionChunks: Int = 3,
    val maxDocumentsPerConversation: Int = 10,
    val maxHistoryMessages: Int = 8,
    val maxContextCharacters: Int = 18_000,
    val maxHistoryCharacters: Int = 6_000,
    val maxExcerptCharacters: Int = 500,
    val maxQuestionCharacters: Int = 2_000,
    val noContextFallbackAnswer: String = "Tài liệu hiện tại không cung cấp đủ thông tin để trả lời câu hỏi này."
) {
    init {
        require(topK in 1..20) { "app.ai.rag.top-k must be between 1 and 20" }
        require(candidateTopK in 1..100) { "app.ai.rag.candidate-top-k must be between 1 and 100" }
        require(similarityThreshold in -1.0..1.0) { "app.ai.rag.similarity-threshold must be between -1.0 and 1.0" }
        require(lexicalRescueThreshold in -1.0..1.0) { "app.ai.rag.lexical-rescue-threshold must be between -1.0 and 1.0" }
        require(lexicalRescueMinScore in 0.0..1.0) { "app.ai.rag.lexical-rescue-min-score must be between 0.0 and 1.0" }
        require(lexicalWeight in 0.0..0.5) { "app.ai.rag.lexical-weight must be between 0.0 and 0.5" }
        require(maxNeighborExpansionChunks in 0..10) { "app.ai.rag.max-neighbor-expansion-chunks must be between 0 and 10" }
        require(maxDocumentsPerConversation in 1..50) { "app.ai.rag.max-documents-per-conversation must be between 1 and 50" }
        require(maxHistoryMessages in 0..30) { "app.ai.rag.max-history-messages must be between 0 and 30" }
        require(maxContextCharacters >= 500) { "app.ai.rag.max-context-characters must be >= 500" }
        require(maxHistoryCharacters >= 0) { "app.ai.rag.max-history-characters must be >= 0" }
        require(maxExcerptCharacters in 50..2_000) { "app.ai.rag.max-excerpt-characters must be between 50 and 2000" }
        require(maxQuestionCharacters in 10..10_000) { "app.ai.rag.max-question-characters must be between 10 and 10000" }
        require(noContextFallbackAnswer.isNotBlank()) { "app.ai.rag.no-context-fallback-answer must not be blank" }
    }
}
