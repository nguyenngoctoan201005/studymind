package com.studymind.backend.ai.vectorstore

import com.studymind.backend.ai.model.DocumentChunk
import com.studymind.backend.ai.model.RetrievedChunk
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import io.qdrant.client.ConditionFactory
import io.qdrant.client.PointIdFactory
import io.qdrant.client.QdrantClient
import io.qdrant.client.ValueFactory
import io.qdrant.client.VectorsFactory
import io.qdrant.client.WithPayloadSelectorFactory
import io.qdrant.client.WithVectorsSelectorFactory
import io.qdrant.client.grpc.Common
import io.qdrant.client.grpc.Points
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class DocumentVectorScope(
    val documentId: UUID,
    val processingVersion: Int
)

interface VectorStoreService {
    fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>)

    fun verifyDocumentVersionChunkCount(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        expectedCount: Int
    )

    fun deleteDocumentVersionVectors(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int
    )

    fun deleteDocumentVectors(
        documentId: UUID,
        userId: UUID
    )

    fun countDocumentVectors(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int? = null
    ): Long

    fun searchDocumentChunks(
        queryVector: FloatArray,
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        topK: Int,
        similarityThreshold: Double
    ): List<RetrievedChunk> = searchMultiDocumentChunks(
        queryVector = queryVector,
        userId = userId,
        documentScopes = listOf(DocumentVectorScope(documentId, processingVersion)),
        topK = topK,
        similarityThreshold = similarityThreshold
    )

    fun searchMultiDocumentChunks(
        queryVector: FloatArray,
        userId: UUID,
        documentScopes: List<DocumentVectorScope>,
        topK: Int,
        similarityThreshold: Double
    ): List<RetrievedChunk>

    fun getDocumentChunksOrdered(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        maxChunks: Int
    ): List<DocumentChunk>

    fun getChunksByIndexes(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        chunkIndexes: Set<Int>
    ): List<DocumentChunk> = emptyList()
}

@Service
class QdrantVectorStoreService(
    private val qdrantClientProvider: ObjectProvider<QdrantClient>,
    private val processingProperties: DocumentProcessingProperties,
    @Value("\${spring.ai.vectorstore.qdrant.collection-name:document_chunks}")
    private val collectionName: String,
    @Value("\${spring.ai.vectorstore.qdrant.content-field-name:doc_content}")
    private val contentFieldName: String
) : VectorStoreService {
    private val log = LoggerFactory.getLogger(QdrantVectorStoreService::class.java)
    private val collectionVerified = AtomicBoolean(false)

    override fun upsertDocumentChunks(chunks: List<DocumentChunk>, embeddings: List<FloatArray>) {
        if (chunks.isEmpty()) return
        require(chunks.size == embeddings.size) {
            "Chunks size (${chunks.size}) must match embeddings size (${embeddings.size})"
        }

        val client = requireClient()
        ensureCollectionCompatible(client)

        val expectedDim = processingProperties.embeddingExpectedDimensions
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()
        val batchSize = processingProperties.qdrantUpsertBatchSize

        val points = chunks.indices.map { idx ->
            val chunk = chunks[idx]
            val vector = embeddings[idx]
            validateSingleVector(vector, expectedDim)

            Points.PointStruct.newBuilder()
                .setId(PointIdFactory.id(chunk.pointId))
                .setVectors(VectorsFactory.vectors(*vector))
                .putPayload(contentFieldName, ValueFactory.value(chunk.content))
                .putPayload(FIELD_DOCUMENT_ID, ValueFactory.value(chunk.documentId.toString()))
                .putPayload(FIELD_USER_ID, ValueFactory.value(chunk.userId.toString()))
                .putPayload(FIELD_CHUNK_ID, ValueFactory.value(chunk.chunkId))
                .putPayload(FIELD_PAGE_NUMBER, ValueFactory.value(chunk.pageNumber.toLong()))
                .putPayload(FIELD_CHUNK_INDEX, ValueFactory.value(chunk.chunkIndex.toLong()))
                .putPayload(FIELD_PROCESSING_VERSION, ValueFactory.value(chunk.processingVersion.toLong()))
                .build()
        }

        for (batch in points.chunked(batchSize)) {
            val request = Points.UpsertPoints.newBuilder()
                .setCollectionName(collectionName)
                .setWait(true)
                .addAllPoints(batch)
                .build()
            try {
                client.upsertAsync(request, timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (ex: InterruptedException) {
                Thread.currentThread().interrupt()
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Qdrant upsert was interrupted", cause = ex)
            } catch (ex: Exception) {
                log.error("Failed to upsert {} points into Qdrant collection '{}'", batch.size, collectionName, ex)
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Failed to write vectors to Qdrant", cause = ex)
            }
        }
    }

    override fun verifyDocumentVersionChunkCount(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        expectedCount: Int
    ) {
        val actualCount = countDocumentVectors(documentId, userId, processingVersion)
        if (actualCount != expectedCount.toLong()) {
            throw BusinessException(
                errorCode = ErrorCode.VECTOR_DB_ERROR,
                message = "Qdrant vector count verification failed for document $documentId v$processingVersion: expected $expectedCount, found $actualCount"
            )
        }
    }

    override fun deleteDocumentVersionVectors(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int
    ) {
        val filter = buildFilter(documentId, userId, processingVersion)
        deleteByFilter(filter, "documentId=$documentId version=$processingVersion")
    }

    override fun deleteDocumentVectors(
        documentId: UUID,
        userId: UUID
    ) {
        val filter = buildFilter(documentId, userId, processingVersion = null)
        deleteByFilter(filter, "documentId=$documentId")
    }

    override fun countDocumentVectors(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int?
    ): Long {
        val client = requireClient()
        val filter = buildFilter(documentId, userId, processingVersion)
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()

        return try {
            client.countAsync(collectionName, filter, true, timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Qdrant count operation was interrupted", cause = ex)
        } catch (ex: Exception) {
            log.error("Failed to count vectors in Qdrant collection '{}' for documentId={}", collectionName, documentId, ex)
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Failed to query vector count from Qdrant", cause = ex)
        }
    }

    override fun searchMultiDocumentChunks(
        queryVector: FloatArray,
        userId: UUID,
        documentScopes: List<DocumentVectorScope>,
        topK: Int,
        similarityThreshold: Double
    ): List<RetrievedChunk> {
        if (documentScopes.isEmpty()) return emptyList()

        val client = requireClient()
        validateSingleVector(queryVector, processingProperties.embeddingExpectedDimensions)

        val allowedVersionByDocId = documentScopes.associate { it.documentId to it.processingVersion }
        val filter = buildMultiDocumentFilter(userId, documentScopes)
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()

        val searchRequest = Points.SearchPoints.newBuilder()
            .setCollectionName(collectionName)
            .addAllVector(queryVector.asList())
            .setFilter(filter)
            .setLimit(topK.toLong())
            .setScoreThreshold(similarityThreshold.toFloat())
            .setWithPayload(WithPayloadSelectorFactory.enable(true))
            .build()

        val scoredPoints = try {
            client.searchAsync(searchRequest, timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Qdrant search operation was interrupted", cause = ex)
        } catch (ex: Exception) {
            log.error(
                "Failed to search vectors in Qdrant collection '{}' for userId={} scopeCount={}",
                collectionName,
                userId,
                documentScopes.size,
                ex
            )
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Failed to retrieve relevant chunks from Qdrant", cause = ex)
        }

        return scoredPoints.mapNotNull { scored ->
            val pointUuid = parsePointUuid(scored.id) ?: return@mapNotNull null
            val payload = scored.payloadMap
            val content = payload[contentFieldName]?.stringValue?.trim()
            if (content.isNullOrEmpty()) return@mapNotNull null

            val payloadUserId = payload[FIELD_USER_ID]?.stringValue
            val payloadDocId = try {
                payload[FIELD_DOCUMENT_ID]?.stringValue?.let(UUID::fromString)
            } catch (_: IllegalArgumentException) {
                null
            }
            val payloadVersion = payload[FIELD_PROCESSING_VERSION]?.integerValue?.toInt()

            val expectedVersion = payloadDocId?.let { allowedVersionByDocId[it] }
            if (payloadUserId != userId.toString() || payloadDocId == null || expectedVersion == null || payloadVersion != expectedVersion) {
                log.warn("Filtered out Qdrant point {} whose payload did not match requested multi-doc scope", pointUuid)
                return@mapNotNull null
            }

            val pageNumber = (payload[FIELD_PAGE_NUMBER]?.integerValue?.toInt() ?: 1).coerceAtLeast(1)
            val chunkIndex = (payload[FIELD_CHUNK_INDEX]?.integerValue?.toInt() ?: 0).coerceAtLeast(0)
            val chunkId = payload[FIELD_CHUNK_ID]?.stringValue
                ?: DocumentChunk.buildChunkId(payloadDocId, expectedVersion, pageNumber, chunkIndex)

            RetrievedChunk(
                pointId = pointUuid,
                chunkId = chunkId,
                documentId = payloadDocId,
                userId = userId,
                pageNumber = pageNumber,
                chunkIndex = chunkIndex,
                processingVersion = expectedVersion,
                content = content,
                score = scored.score.toDouble().coerceIn(-1.0, 1.0)
            )
        }
    }

    private fun buildMultiDocumentFilter(
        userId: UUID,
        documentScopes: List<DocumentVectorScope>
    ): Common.Filter {
        if (documentScopes.size == 1) {
            val single = documentScopes.first()
            return buildFilter(single.documentId, userId, single.processingVersion)
        }

        val docOrBranchBuilder = Common.Filter.newBuilder()
        for (scope in documentScopes) {
            val pairFilter = Common.Filter.newBuilder()
                .addMust(ConditionFactory.matchKeyword(FIELD_DOCUMENT_ID, scope.documentId.toString()))
                .addMust(ConditionFactory.match(FIELD_PROCESSING_VERSION, scope.processingVersion.toLong()))
                .build()
            docOrBranchBuilder.addShould(ConditionFactory.filter(pairFilter))
        }

        return Common.Filter.newBuilder()
            .addMust(ConditionFactory.matchKeyword(FIELD_USER_ID, userId.toString()))
            .addMust(ConditionFactory.filter(docOrBranchBuilder.build()))
            .build()
    }

    override fun getDocumentChunksOrdered(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        maxChunks: Int
    ): List<DocumentChunk> {
        val client = requireClient()
        val filter = buildFilter(documentId, userId, processingVersion)
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()

        val collected = mutableListOf<DocumentChunk>()
        var nextOffset: Common.PointId? = null
        val pageLimit = minOf(SCROLL_PAGE_SIZE, maxChunks.coerceAtLeast(1))

        while (collected.size < maxChunks) {
            val builder = Points.ScrollPoints.newBuilder()
                .setCollectionName(collectionName)
                .setFilter(filter)
                .setLimit(minOf(pageLimit, maxChunks - collected.size))
                .setWithPayload(WithPayloadSelectorFactory.enable(true))
                .setWithVectors(WithVectorsSelectorFactory.enable(false))

            if (nextOffset != null) {
                builder.setOffset(nextOffset)
            }

            val response = try {
                client.scrollAsync(builder.build(), timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (ex: InterruptedException) {
                Thread.currentThread().interrupt()
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Qdrant scroll operation was interrupted", cause = ex)
            } catch (ex: Exception) {
                log.error(
                    "Failed to scroll chunks from Qdrant collection '{}' for documentId={} version={}",
                    collectionName,
                    documentId,
                    processingVersion,
                    ex
                )
                throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Failed to load document chunks from Qdrant", cause = ex)
            }

            for (point in response.resultList) {
                val pointUuid = parsePointUuid(point.id) ?: continue
                val payload = point.payloadMap
                val content = payload[contentFieldName]?.stringValue?.trim()
                if (content.isNullOrEmpty()) continue

                val payloadDocId = payload[FIELD_DOCUMENT_ID]?.stringValue
                val payloadUserId = payload[FIELD_USER_ID]?.stringValue
                val payloadVersion = payload[FIELD_PROCESSING_VERSION]?.integerValue?.toInt()
                if (payloadDocId != documentId.toString() || payloadUserId != userId.toString() || payloadVersion != processingVersion) {
                    continue
                }

                val pageNumber = (payload[FIELD_PAGE_NUMBER]?.integerValue?.toInt() ?: 1).coerceAtLeast(1)
                val chunkIndex = (payload[FIELD_CHUNK_INDEX]?.integerValue?.toInt() ?: 0).coerceAtLeast(0)
                val chunkId = payload[FIELD_CHUNK_ID]?.stringValue
                    ?: DocumentChunk.buildChunkId(documentId, processingVersion, pageNumber, chunkIndex)

                collected.add(
                    DocumentChunk(
                        pointId = pointUuid,
                        chunkId = chunkId,
                        documentId = documentId,
                        userId = userId,
                        pageNumber = pageNumber,
                        chunkIndex = chunkIndex,
                        processingVersion = processingVersion,
                        content = content,
                        estimatedTokens = 0
                    )
                )
            }

            if (!response.hasNextPageOffset() || response.resultList.isEmpty()) {
                break
            }
            nextOffset = response.nextPageOffset
        }

        return collected
            .distinctBy { it.pointId }
            .sortedWith(compareBy<DocumentChunk>({ it.pageNumber }, { it.chunkIndex }))
    }

    override fun getChunksByIndexes(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int,
        chunkIndexes: Set<Int>
    ): List<DocumentChunk> {
        val validIndexes = chunkIndexes.filter { it >= 0 }.distinct()
        if (validIndexes.isEmpty()) return emptyList()

        val client = qdrantClientProvider.ifAvailable ?: return emptyList()
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()

        val indexOrFilter = Common.Filter.newBuilder()
        for (idx in validIndexes) {
            indexOrFilter.addShould(ConditionFactory.match(FIELD_CHUNK_INDEX, idx.toLong()))
        }

        val filter = Common.Filter.newBuilder()
            .addMust(ConditionFactory.matchKeyword(FIELD_DOCUMENT_ID, documentId.toString()))
            .addMust(ConditionFactory.matchKeyword(FIELD_USER_ID, userId.toString()))
            .addMust(ConditionFactory.match(FIELD_PROCESSING_VERSION, processingVersion.toLong()))
            .addMust(ConditionFactory.filter(indexOrFilter.build()))
            .build()

        val request = Points.ScrollPoints.newBuilder()
            .setCollectionName(collectionName)
            .setFilter(filter)
            .setLimit(validIndexes.size)
            .setWithPayload(WithPayloadSelectorFactory.enable(true))
            .setWithVectors(WithVectorsSelectorFactory.enable(false))
            .build()

        val response = try {
            client.scrollAsync(request, timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            return emptyList()
        } catch (ex: Exception) {
            log.warn(
                "Neighbor chunk lookup failed for documentId={} version={} indexes={}: {}",
                documentId,
                processingVersion,
                validIndexes,
                ex.javaClass.simpleName
            )
            return emptyList()
        }

        val expectedIndexSet = validIndexes.toSet()
        return response.resultList.mapNotNull { point ->
            val pointUuid = parsePointUuid(point.id) ?: return@mapNotNull null
            val payload = point.payloadMap
            val content = payload[contentFieldName]?.stringValue?.trim()
            if (content.isNullOrEmpty()) return@mapNotNull null

            val payloadDocId = payload[FIELD_DOCUMENT_ID]?.stringValue
            val payloadUserId = payload[FIELD_USER_ID]?.stringValue
            val payloadVersion = payload[FIELD_PROCESSING_VERSION]?.integerValue?.toInt()
            if (payloadDocId != documentId.toString() || payloadUserId != userId.toString() || payloadVersion != processingVersion) {
                return@mapNotNull null
            }

            val pageNumber = (payload[FIELD_PAGE_NUMBER]?.integerValue?.toInt() ?: 1).coerceAtLeast(1)
            val chunkIndex = (payload[FIELD_CHUNK_INDEX]?.integerValue?.toInt() ?: -1)
            if (chunkIndex !in expectedIndexSet) return@mapNotNull null

            val chunkId = payload[FIELD_CHUNK_ID]?.stringValue
                ?: DocumentChunk.buildChunkId(documentId, processingVersion, pageNumber, chunkIndex)

            DocumentChunk(
                pointId = pointUuid,
                chunkId = chunkId,
                documentId = documentId,
                userId = userId,
                pageNumber = pageNumber,
                chunkIndex = chunkIndex,
                processingVersion = processingVersion,
                content = content,
                estimatedTokens = 0
            )
        }.sortedBy { it.chunkIndex }
    }

    private fun parsePointUuid(pointId: Common.PointId): UUID? = try {
        if (pointId.hasUuid()) UUID.fromString(pointId.uuid) else null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun deleteByFilter(filter: Common.Filter, context: String) {
        val client = requireClient()
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()

        val request = Points.DeletePoints.newBuilder()
            .setCollectionName(collectionName)
            .setWait(true)
            .setPoints(Points.PointsSelector.newBuilder().setFilter(filter).build())
            .build()

        try {
            client.deleteAsync(request, timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
            log.info("Deleted Qdrant vectors in collection '{}' for {}", collectionName, context)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Qdrant delete operation was interrupted", cause = ex)
        } catch (ex: Exception) {
            log.error("Failed to delete Qdrant vectors in collection '{}' for {}", collectionName, context, ex)
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Failed to delete vectors from Qdrant", cause = ex)
        }
    }

    private fun ensureCollectionCompatible(client: QdrantClient) {
        if (collectionVerified.get()) return
        val timeout = processingProperties.qdrantTimeout
        val timeoutMs = timeout.toMillis()
        val expectedDim = processingProperties.embeddingExpectedDimensions.toLong()

        val info = try {
            client.getCollectionInfoAsync(collectionName, timeout).get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw BusinessException(ErrorCode.VECTOR_DB_ERROR, "Qdrant collection check was interrupted", cause = ex)
        } catch (ex: Exception) {
            log.error("Failed to inspect Qdrant collection '{}'", collectionName, ex)
            throw BusinessException(
                ErrorCode.VECTOR_DB_ERROR,
                "Qdrant collection '$collectionName' is unavailable or does not exist",
                cause = ex
            )
        }

        val vectorsConfig = info.config.params.vectorsConfig
        if (vectorsConfig.hasParams()) {
            val actualDim = vectorsConfig.params.size
            if (actualDim != expectedDim) {
                throw BusinessException(
                    ErrorCode.VECTOR_DB_ERROR,
                    "Qdrant collection '$collectionName' vector dimension mismatch: expected $expectedDim, actual $actualDim"
                )
            }
        }
        collectionVerified.set(true)
    }

    private fun buildFilter(
        documentId: UUID,
        userId: UUID,
        processingVersion: Int?
    ): Common.Filter {
        val builder = Common.Filter.newBuilder()
            .addMust(ConditionFactory.matchKeyword(FIELD_DOCUMENT_ID, documentId.toString()))
            .addMust(ConditionFactory.matchKeyword(FIELD_USER_ID, userId.toString()))
        if (processingVersion != null) {
            builder.addMust(ConditionFactory.match(FIELD_PROCESSING_VERSION, processingVersion.toLong()))
        }
        return builder.build()
    }

    private fun validateSingleVector(vector: FloatArray, expectedDim: Int) {
        if (vector.size != expectedDim) {
            throw BusinessException(
                ErrorCode.EMBEDDING_SERVICE_ERROR,
                "Vector dimension mismatch: expected $expectedDim, got ${vector.size}"
            )
        }
        if (vector.any { !it.isFinite() }) {
            throw BusinessException(
                ErrorCode.EMBEDDING_SERVICE_ERROR,
                "Vector contains NaN or Infinity"
            )
        }
    }

    private fun requireClient(): QdrantClient =
        qdrantClientProvider.ifAvailable
            ?: throw BusinessException(
                ErrorCode.VECTOR_DB_ERROR,
                "Qdrant client is not configured or unavailable"
            )

    companion object {
        const val FIELD_DOCUMENT_ID = "document_id"
        const val FIELD_USER_ID = "user_id"
        const val FIELD_CHUNK_ID = "chunk_id"
        const val FIELD_PAGE_NUMBER = "page_number"
        const val FIELD_CHUNK_INDEX = "chunk_index"
        const val FIELD_PROCESSING_VERSION = "processing_version"
        private const val SCROLL_PAGE_SIZE = 100
    }
}
