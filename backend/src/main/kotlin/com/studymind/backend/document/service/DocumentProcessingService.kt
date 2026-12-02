package com.studymind.backend.document.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.document.dto.DocumentProcessingResponse
import com.studymind.backend.document.enums.DocumentStatus
import org.slf4j.LoggerFactory
import org.springframework.core.task.TaskRejectedException
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.util.UUID

data class DocumentUploadedEvent(
    val documentId: UUID,
    val userId: UUID
)

@Service
class DocumentProcessingService(
    private val stateService: DocumentProcessingStateService,
    private val worker: DocumentProcessingWorker,
    private val processingProperties: DocumentProcessingProperties
) {
    private val log = LoggerFactory.getLogger(DocumentProcessingService::class.java)

    fun requestProcess(userId: UUID, documentId: UUID): DocumentProcessingResponse {
        val job = stateService.claimUploadedForProcessing(userId, documentId)
        dispatchOrRevert(job)
        return DocumentProcessingResponse(
            documentId = job.documentId,
            status = DocumentStatus.PROCESSING,
            processingVersion = job.processingVersion
        )
    }

    fun requestRetry(userId: UUID, documentId: UUID): DocumentProcessingResponse {
        val job = stateService.claimFailedForRetry(userId, documentId)
        dispatchOrRevert(job)
        return DocumentProcessingResponse(
            documentId = job.documentId,
            status = DocumentStatus.PROCESSING,
            processingVersion = job.processingVersion
        )
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun onDocumentUploaded(event: DocumentUploadedEvent) {
        if (!processingProperties.autoProcessOnUpload) {
            return
        }
        triggerAfterUploadCommit(event.documentId, event.userId)
    }

    fun triggerAfterUploadCommit(documentId: UUID, userId: UUID): Boolean {
        val job = try {
            stateService.tryClaimUploadedForAutoProcess(userId, documentId)
        } catch (ex: Exception) {
            log.warn("Could not claim uploaded document id={} for automatic processing: {}", documentId, ex.message)
            return false
        } ?: return false

        return try {
            worker.submit(job)
            log.info("Auto-dispatched document processing documentId={} version={}", job.documentId, job.processingVersion)
            true
        } catch (ex: TaskRejectedException) {
            log.warn(
                "Processing queue rejected auto-dispatch for documentId={}; reverting status to UPLOADED",
                job.documentId
            )
            stateService.revertClaim(job)
            false
        } catch (ex: Exception) {
            log.error("Unexpected failure dispatching documentId={}; reverting status to UPLOADED", job.documentId, ex)
            stateService.revertClaim(job)
            false
        }
    }

    private fun dispatchOrRevert(job: ClaimedProcessingJob) {
        try {
            worker.submit(job)
        } catch (ex: TaskRejectedException) {
            log.warn("Processing queue rejected documentId={}; reverting claim to {}", job.documentId, job.previousStatus)
            stateService.revertClaim(job)
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_PROCESSING_UNAVAILABLE,
                message = "Document processing queue is full; please try again shortly",
                cause = ex
            )
        } catch (ex: Exception) {
            log.error("Failed to dispatch documentId={}; reverting claim to {}", job.documentId, job.previousStatus, ex)
            stateService.revertClaim(job)
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_PROCESSING_UNAVAILABLE,
                message = "Unable to enqueue document processing task",
                cause = ex
            )
        }
    }
}
