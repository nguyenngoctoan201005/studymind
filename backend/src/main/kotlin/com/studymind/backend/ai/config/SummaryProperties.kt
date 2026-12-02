package com.studymind.backend.ai.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "app.ai.summary")
class SummaryProperties(
    val maxGroupCharacters: Int = 10_000,
    val maxGroups: Int = 12,
    val maxChunksToSummarize: Int = 400,
    val maxReduceInputCharacters: Int = 14_000,
    val maxLlmCalls: Int = 15
) {
    init {
        require(maxGroupCharacters >= 200) { "app.ai.summary.max-group-characters must be >= 200" }
        require(maxGroups in 1..50) { "app.ai.summary.max-groups must be between 1 and 50" }
        require(maxChunksToSummarize in 1..4_000) { "app.ai.summary.max-chunks-to-summarize must be between 1 and 4000" }
        require(maxReduceInputCharacters >= 500) { "app.ai.summary.max-reduce-input-characters must be >= 500" }
        require(maxLlmCalls in 1..60) { "app.ai.summary.max-llm-calls must be between 1 and 60" }
    }
}
