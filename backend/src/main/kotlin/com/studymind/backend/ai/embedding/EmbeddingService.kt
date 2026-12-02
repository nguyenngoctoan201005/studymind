package com.studymind.backend.ai.embedding

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import org.slf4j.LoggerFactory
import org.springframework.ai.embedding.EmbeddingModel
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

interface EmbeddingService {
    fun embedTexts(texts: List<String>): List<FloatArray>
}

@Service
class OllamaEmbeddingService(
    private val embeddingModelProvider: ObjectProvider<EmbeddingModel>,
    private val processingProperties: DocumentProcessingProperties
) : EmbeddingService {
    private val log = LoggerFactory.getLogger(OllamaEmbeddingService::class.java)
    private val timeoutExecutor = Executors.newVirtualThreadPerTaskExecutor()

    override fun embedTexts(texts: List<String>): List<FloatArray> {
        if (texts.isEmpty()) return emptyList()

        val embeddingModel = embeddingModelProvider.ifAvailable
            ?: throw BusinessException(
                errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                message = "Embedding model is not configured or unavailable"
            )

        val batchSize = processingProperties.embeddingBatchSize
        val expectedDim = processingProperties.embeddingExpectedDimensions
        val results = ArrayList<FloatArray>(texts.size)

        val batches = texts.chunked(batchSize)
        for ((batchIndex, batch) in batches.withIndex()) {
            val vectors = embedBatchWithRetry(embeddingModel, batch, batchIndex + 1, batches.size)
            validateVectors(vectors, expectedCount = batch.size, expectedDim = expectedDim)
            results.addAll(vectors)
        }

        return results
    }

    private fun embedBatchWithRetry(
        embeddingModel: EmbeddingModel,
        batch: List<String>,
        batchNumber: Int,
        totalBatches: Int
    ): List<FloatArray> {
        val maxRetries = processingProperties.embeddingMaxRetries
        val timeoutMs = processingProperties.embeddingTimeout.toMillis()
        var lastError: Throwable? = null

        for (attempt in 0..maxRetries) {
            try {
                val future = CompletableFuture.supplyAsync({ embeddingModel.embed(batch) }, timeoutExecutor)
                return try {
                    future.get(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (ex: TimeoutException) {
                    future.cancel(true)
                    throw ex
                } catch (ex: ExecutionException) {
                    throw ex.cause ?: ex
                }
            } catch (ex: InterruptedException) {
                Thread.currentThread().interrupt()
                throw BusinessException(
                    errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                    message = "Embedding generation was interrupted",
                    cause = ex
                )
            } catch (ex: BusinessException) {
                throw ex
            } catch (ex: Throwable) {
                lastError = ex
                if (!isRetryable(ex) || attempt >= maxRetries) {
                    break
                }
                val delayMs = processingProperties.embeddingRetryDelayMs * (attempt + 1)
                log.warn(
                    "Transient embedding error on batch {}/{} (attempt {}/{}), retrying in {}ms: {}",
                    batchNumber,
                    totalBatches,
                    attempt + 1,
                    maxRetries + 1,
                    delayMs,
                    ex.javaClass.simpleName
                )
                if (delayMs > 0) {
                    try {
                        Thread.sleep(delayMs)
                    } catch (ie: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw BusinessException(
                            errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                            message = "Embedding retry was interrupted",
                            cause = ie
                        )
                    }
                }
            }
        }

        log.error(
            "Embedding generation failed on batch {}/{} after {} attempt(s)",
            batchNumber,
            totalBatches,
            maxRetries + 1,
            lastError
        )
        throw BusinessException(
            errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
            message = "Failed to generate embeddings from Ollama service",
            cause = lastError
        )
    }

    private fun validateVectors(
        vectors: List<FloatArray>,
        expectedCount: Int,
        expectedDim: Int
    ) {
        if (vectors.size != expectedCount) {
            throw BusinessException(
                errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                message = "Embedding provider returned ${vectors.size} vectors for $expectedCount input chunks"
            )
        }

        for (vector in vectors) {
            if (vector.size != expectedDim) {
                throw BusinessException(
                    errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                    message = "Embedding vector dimension mismatch: expected $expectedDim, got ${vector.size}"
                )
            }
            var hasNonZero = false
            for (value in vector) {
                if (!value.isFinite()) {
                    throw BusinessException(
                        errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                        message = "Embedding vector contains non-finite values (NaN or Infinity)"
                    )
                }
                if (value != 0f) {
                    hasNonZero = true
                }
            }
            if (!hasNonZero) {
                throw BusinessException(
                    errorCode = ErrorCode.EMBEDDING_SERVICE_ERROR,
                    message = "Embedding provider returned an all-zero vector"
                )
            }
        }
    }

    private fun isRetryable(ex: Throwable): Boolean {
        if (ex is HttpClientErrorException) return false
        if (ex is IllegalArgumentException) return false
        return true
    }
}
