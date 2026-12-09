package com.studymind.backend.ai.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "app.ai.summary")
class SummaryProperties(
    val maxGroupCharacters: Int = 20_000,
    val maxGroups: Int = 16,
    val maxChunksToSummarize: Int = 600,
    val maxReduceInputCharacters: Int = 28_000,
    val maxLlmCalls: Int = 20,
    val maxTokens: Int = 3_072,
    val shortMaxTokens: Int = 1_024
) {
    init {
        require(maxGroupCharacters >= 200) { "app.ai.summary.max-group-characters must be >= 200" }
        require(maxGroups in 1..50) { "app.ai.summary.max-groups must be between 1 and 50" }
        require(maxChunksToSummarize in 1..4_000) { "app.ai.summary.max-chunks-to-summarize must be between 1 and 4000" }
        require(maxReduceInputCharacters >= 500) { "app.ai.summary.max-reduce-input-characters must be >= 500" }
        require(maxLlmCalls in 1..60) { "app.ai.summary.max-llm-calls must be between 1 and 60" }
        require(maxTokens in 256..16_384) { "app.ai.summary.max-tokens must be between 256 and 16384" }
        require(shortMaxTokens in 128..4_096) { "app.ai.summary.short-max-tokens must be between 128 and 4096" }
    }
}
