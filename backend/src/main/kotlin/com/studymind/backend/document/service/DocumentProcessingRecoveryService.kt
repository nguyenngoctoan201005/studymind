package com.studymind.backend.document.service

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.document.config.DocumentProcessingProperties
import com.studymind.backend.document.enums.DocumentStatus
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service

@Service
class DocumentProcessingRecoveryService(
    private val stateService: DocumentProcessingStateService,
    private val vectorStoreService: VectorStoreService,
    private val processingWorker: DocumentProcessingWorker,
    private val processingService: DocumentProcessingService,
    private val processingProperties: DocumentProcessingProperties
) {
    private val log = LoggerFactory.getLogger(DocumentProcessingRecoveryService::class.java)

    @EventListener(ApplicationReadyEvent::class)
    fun onApplicationReady() {
        if (!processingProperties.recoveryEnabled) {
            return
        }
        val recoveredProcessing = recoverInterruptedProcessingJobs()
        val dispatchedUploads = if (processingProperties.autoProcessOnUpload) {
            dispatchPendingUploadedDocuments()
        } else {
            0
        }
        if (recoveredProcessing > 0 || dispatchedUploads > 0) {
            log.info(
                "Document processing startup recovery complete: interruptedToFailed={}, pendingUploadsDispatched={}",
                recoveredProcessing,
                dispatchedUploads
            )
        }
    }

    fun recoverInterruptedProcessingJobs(): Int {
        val stuckDocuments = stateService.findSnapshotsByStatus(DocumentStatus.PROCESSING)
        var recoveredCount = 0

        for (doc in stuckDocuments) {
            if (processingWorker.isJobActive(doc.documentId)) {
                continue
            }

            var cleanupSuffix = ""
            try {
                vectorStoreService.deleteDocumentVersionVectors(
                    documentId = doc.documentId,
                    userId = doc.userId,
                    processingVersion = doc.processingVersion
                )
            } catch (ex: Exception) {
                log.error(
                    "Recovery vector cleanup failed for interrupted documentId={} version={}",
                    doc.documentId,
                    doc.processingVersion,
                    ex
                )
                cleanupSuffix = " (vector cleanup pending retry)"
            }

            val markedFailed = stateService.failProcessing(
                documentId = doc.documentId,
                processingVersion = doc.processingVersion,
                rawErrorMessage = "Document processing was interrupted by server restart. Please retry.$cleanupSuffix"
            )
            if (markedFailed) {
                recoveredCount++
                log.warn(
                    "Recovered interrupted PROCESSING documentId={} version={} -> FAILED",
                    doc.documentId,
                    doc.processingVersion
                )
            }
        }

        return recoveredCount
    }

    fun dispatchPendingUploadedDocuments(): Int {
        val pendingUploads = stateService.findSnapshotsByStatus(DocumentStatus.UPLOADED)
        var dispatched = 0

        for (doc in pendingUploads) {
            if (processingWorker.isJobActive(doc.documentId)) {
                continue
            }
            if (processingService.triggerAfterUploadCommit(doc.documentId, doc.userId)) {
                dispatched++
            } else {
                break
            }
        }

        return dispatched
    }
}
