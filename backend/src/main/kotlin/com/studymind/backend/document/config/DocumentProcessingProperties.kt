package com.studymind.backend.document.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "app.document.processing")
class DocumentProcessingProperties(
    val autoProcessOnUpload: Boolean = true,
    val recoveryEnabled: Boolean = true,
    val workerCorePoolSize: Int = 1,
    val workerMaxPoolSize: Int = 1,
    val workerQueueCapacity: Int = 50,
    val maxPages: Int = 500,
    val maxExtractedCharacters: Int = 2_000_000,
    val maxChunksPerDocument: Int = 4_000,
    val chunkSizeTokens: Int = 500,
    val chunkOverlapTokens: Int = 100,
    val maxChunkCharacters: Int = 4_000,
    val embeddingBatchSize: Int = 16,
    val embeddingExpectedDimensions: Int = 1024,
    val embeddingTimeout: Duration = Duration.ofSeconds(60),
    val embeddingMaxRetries: Int = 2,
    val embeddingRetryDelayMs: Long = 500,
    val qdrantTimeout: Duration = Duration.ofSeconds(30),
    val qdrantUpsertBatchSize: Int = 64
) {
    init {
        require(workerCorePoolSize >= 1) { "workerCorePoolSize must be >= 1" }
        require(workerMaxPoolSize >= workerCorePoolSize) { "workerMaxPoolSize must be >= workerCorePoolSize" }
        require(workerQueueCapacity >= 1) { "workerQueueCapacity must be >= 1" }
        require(maxPages >= 1) { "maxPages must be >= 1" }
        require(maxExtractedCharacters >= 1_000) { "maxExtractedCharacters must be >= 1000" }
        require(maxChunksPerDocument >= 1) { "maxChunksPerDocument must be >= 1" }
        require(chunkSizeTokens >= 10) { "chunkSizeTokens must be >= 10" }
        require(chunkOverlapTokens in 0 until chunkSizeTokens) {
            "chunkOverlapTokens ($chunkOverlapTokens) must be >= 0 and < chunkSizeTokens ($chunkSizeTokens)"
        }
        require(maxChunkCharacters >= 200) { "maxChunkCharacters must be >= 200" }
        require(embeddingBatchSize in 1..128) { "embeddingBatchSize must be between 1 and 128" }
        require(embeddingExpectedDimensions >= 1) { "embeddingExpectedDimensions must be >= 1" }
        require(!embeddingTimeout.isZero && !embeddingTimeout.isNegative) { "embeddingTimeout must be positive" }
        require(embeddingMaxRetries in 0..5) { "embeddingMaxRetries must be between 0 and 5" }
        require(embeddingRetryDelayMs >= 0) { "embeddingRetryDelayMs must be >= 0" }
        require(!qdrantTimeout.isZero && !qdrantTimeout.isNegative) { "qdrantTimeout must be positive" }
        require(qdrantUpsertBatchSize in 1..500) { "qdrantUpsertBatchSize must be between 1 and 500" }
    }
}
