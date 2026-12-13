package com.studymind.backend.document.service

import com.studymind.backend.ai.chunking.ChunkingService
import com.studymind.backend.ai.embedding.EmbeddingService
import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.document.enums.DocumentSourceFormat
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.stereotype.Service
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Service
class DocumentProcessingWorker(
    private val stateService: DocumentProcessingStateService,
    private val documentExtractionService: DocumentExtractionService,
    private val chunkingService: ChunkingService,
    private val embeddingService: EmbeddingService,
    private val vectorStoreService: VectorStoreService,
    @Qualifier("documentProcessingExecutor")
    private val executor: ThreadPoolTaskExecutor
) {
    private val log = LoggerFactory.getLogger(DocumentProcessingWorker::class.java)
    private val activeJobs = ConcurrentHashMap<UUID, Int>()

    fun submit(job: ClaimedProcessingJob) {
        executor.execute {
            executeJob(job)
        }
    }

    fun isJobActive(documentId: UUID): Boolean = activeJobs.containsKey(documentId)

    internal fun executeJob(job: ClaimedProcessingJob) {
        activeJobs[job.documentId] = job.processingVersion
        var upsertAttempted = false

        try {
            if (!stateService.isStillActiveOwner(job.documentId, job.processingVersion)) {
                log.info(
                    "Skipping stale processing job documentId={} version={}",
                    job.documentId,
                    job.processingVersion
                )
                return
            }

            if (job.isRetry || job.processingVersion > 1) {
                log.info(
                    "Cleaning up previous Qdrant vectors before retry documentId={} version={}",
                    job.documentId,
                    job.processingVersion
                )
                vectorStoreService.deleteDocumentVectors(job.documentId, job.userId)
                if (!stateService.isStillActiveOwner(job.documentId, job.processingVersion)) {
                    log.info("Job superseded after pre-retry cleanup documentId={} version={}", job.documentId, job.processingVersion)
                    return
                }
            }

            val extractionResult = documentExtractionService.extractPages(job.filePath, job.sourceFormat)

            if (job.sourceFormat != DocumentSourceFormat.PDF) {
                stateService.saveExtractedPages(
                    documentId = job.documentId,
                    processingVersion = job.processingVersion,
                    pages = extractionResult.pages
                )
            }

            val chunks = chunkingService.chunkPages(
                documentId = job.documentId,
                userId = job.userId,
                processingVersion = job.processingVersion,
                pages = extractionResult.pages
            )

            if (!stateService.isStillActiveOwner(job.documentId, job.processingVersion)) {
                log.info("Job superseded before embedding documentId={} version={}", job.documentId, job.processingVersion)
                return
            }

            val embeddings = embeddingService.embedTexts(chunks.map { it.content })

            if (!stateService.isStillActiveOwner(job.documentId, job.processingVersion)) {
                log.info("Job superseded before Qdrant upsert documentId={} version={}", job.documentId, job.processingVersion)
                return
            }

            upsertAttempted = true
            vectorStoreService.upsertDocumentChunks(chunks, embeddings)
            vectorStoreService.verifyDocumentVersionChunkCount(
                documentId = job.documentId,
                userId = job.userId,
                processingVersion = job.processingVersion,
                expectedCount = chunks.size
            )

            val completed = stateService.completeProcessing(
                documentId = job.documentId,
                processingVersion = job.processingVersion,
                totalPages = extractionResult.totalPages,
                totalChunks = chunks.size
            )

            if (completed) {
                log.info(
                    "Document processing completed documentId={} version={} pages={} chunks={}",
                    job.documentId,
                    job.processingVersion,
                    extractionResult.totalPages,
                    chunks.size
                )
            } else {
                log.warn(
                    "Stale worker prevented from marking READY; compensating Qdrant vectors for documentId={} version={}",
                    job.documentId,
                    job.processingVersion
                )
                cleanupVersionVectorsOnFailure(job)
            }
        } catch (ex: Throwable) {
            log.error(
                "Document processing failed documentId={} version={}: {}",
                job.documentId,
                job.processingVersion,
                ex.message,
                ex
            )

            var cleanupErrorNote: String? = null
            if (upsertAttempted) {
                cleanupErrorNote = cleanupVersionVectorsOnFailure(job)
            }

            val baseSafeMessage = toSafeClientErrorMessage(ex)
            val finalMessage = if (cleanupErrorNote != null) {
                "$baseSafeMessage ($cleanupErrorNote)"
            } else {
                baseSafeMessage
            }

            try {
                stateService.failProcessing(job.documentId, job.processingVersion, finalMessage)
            } catch (stateEx: Throwable) {
                log.error(
                    "Failed to persist FAILED status for documentId={} version={}",
                    job.documentId,
                    job.processingVersion,
                    stateEx
                )
            }
        } finally {
            activeJobs.remove(job.documentId, job.processingVersion)
        }
    }

    private fun cleanupVersionVectorsOnFailure(job: ClaimedProcessingJob): String? {
        return try {
            vectorStoreService.deleteDocumentVersionVectors(
                documentId = job.documentId,
                userId = job.userId,
                processingVersion = job.processingVersion
            )
            null
        } catch (cleanupEx: Throwable) {
            log.error(
                "Vector cleanup compensation failed for documentId={} version={}; retry or delete will re-attempt cleanup",
                job.documentId,
                job.processingVersion,
                cleanupEx
            )
            "vector cleanup pending retry"
        }
    }

    private fun toSafeClientErrorMessage(ex: Throwable): String = when (ex) {
        is BusinessException -> ex.message
        else -> "Document processing failed due to an internal error"
    }
}
