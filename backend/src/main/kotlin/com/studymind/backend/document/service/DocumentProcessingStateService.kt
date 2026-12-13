package com.studymind.backend.document.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.entity.DocumentExtractedPage
import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.repository.DocumentExtractedPageRepository
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.storage.service.FileStorageService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

data class ClaimedProcessingJob(
    val documentId: UUID,
    val userId: UUID,
    val filePath: String,
    val processingVersion: Int,
    val previousVersion: Int,
    val previousStatus: DocumentStatus,
    val previousErrorMessage: String?,
    val isRetry: Boolean,
    val sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF
)

data class RecoverableDocumentSnapshot(
    val documentId: UUID,
    val userId: UUID,
    val filePath: String,
    val processingVersion: Int,
    val status: DocumentStatus,
    val sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF
)

@Service
class DocumentProcessingStateService(
    private val documentRepository: DocumentRepository,
    private val documentExtractedPageRepository: DocumentExtractedPageRepository,
    private val fileStorageService: FileStorageService
) {
    @Transactional
    fun claimUploadedForProcessing(userId: UUID, documentId: UUID): ClaimedProcessingJob {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (!fileStorageService.exists(document.filePath)) {
            throw BusinessException(ErrorCode.FILE_NOT_FOUND)
        }

        if (document.status != DocumentStatus.UPLOADED) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_PROCESS_CONFLICT,
                message = "Document with status '${document.status}' cannot be processed; only UPLOADED documents are eligible"
            )
        }

        val currentVersion = document.processingVersion
        val updatedRows = documentRepository.claimUploadedForProcessing(
            id = documentId,
            userId = userId,
            updatedAt = Instant.now()
        )
        if (updatedRows == 0) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_PROCESS_CONFLICT,
                message = "Document is already being processed or is no longer in UPLOADED status"
            )
        }

        return ClaimedProcessingJob(
            documentId = documentId,
            userId = userId,
            filePath = document.filePath,
            processingVersion = currentVersion,
            previousVersion = currentVersion,
            previousStatus = DocumentStatus.UPLOADED,
            previousErrorMessage = null,
            isRetry = false,
            sourceFormat = document.sourceFormat
        )
    }

    @Transactional
    fun claimFailedForRetry(userId: UUID, documentId: UUID): ClaimedProcessingJob {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (!fileStorageService.exists(document.filePath)) {
            throw BusinessException(ErrorCode.FILE_NOT_FOUND)
        }

        if (document.status != DocumentStatus.FAILED) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_RETRY_CONFLICT,
                message = "Document with status '${document.status}' cannot be retried; only FAILED documents are eligible"
            )
        }

        val previousVersion = document.processingVersion
        val previousError = document.errorMessage
        val updatedRows = documentRepository.claimFailedForRetry(
            id = documentId,
            userId = userId,
            updatedAt = Instant.now()
        )
        if (updatedRows == 0) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_RETRY_CONFLICT,
                message = "Document is already being retried or is no longer in FAILED status"
            )
        }

        return ClaimedProcessingJob(
            documentId = documentId,
            userId = userId,
            filePath = document.filePath,
            processingVersion = previousVersion + 1,
            previousVersion = previousVersion,
            previousStatus = DocumentStatus.FAILED,
            previousErrorMessage = previousError,
            isRetry = true,
            sourceFormat = document.sourceFormat
        )
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun tryClaimUploadedForAutoProcess(userId: UUID, documentId: UUID): ClaimedProcessingJob? {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId) ?: return null
        if (document.status != DocumentStatus.UPLOADED) return null
        if (!fileStorageService.exists(document.filePath)) return null

        val currentVersion = document.processingVersion
        val updatedRows = documentRepository.claimUploadedForProcessing(
            id = documentId,
            userId = userId,
            updatedAt = Instant.now()
        )
        if (updatedRows == 0) return null

        return ClaimedProcessingJob(
            documentId = documentId,
            userId = userId,
            filePath = document.filePath,
            processingVersion = currentVersion,
            previousVersion = currentVersion,
            previousStatus = DocumentStatus.UPLOADED,
            previousErrorMessage = null,
            isRetry = false,
            sourceFormat = document.sourceFormat
        )
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun saveExtractedPages(
        documentId: UUID,
        processingVersion: Int,
        pages: List<ExtractedPage>
    ) {
        if (pages.isEmpty()) return
        val documentRef = documentRepository.getReferenceById(documentId)
        documentExtractedPageRepository.deleteAllByDocument_Id(documentId)
        documentExtractedPageRepository.flush()
        val entities = pages.map { page ->
            DocumentExtractedPage(
                document = documentRef,
                processingVersion = processingVersion,
                pageNumber = page.pageNumber,
                pageTitle = page.pageTitle?.take(255),
                content = page.text
            )
        }
        documentExtractedPageRepository.saveAll(entities)
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun revertClaim(job: ClaimedProcessingJob) {
        documentRepository.revertProcessingClaim(
            id = job.documentId,
            expectedVersion = job.processingVersion,
            targetStatus = job.previousStatus,
            restoredVersion = job.previousVersion,
            errorMessage = job.previousErrorMessage,
            updatedAt = Instant.now()
        )
    }

    @Transactional(readOnly = true)
    fun isStillActiveOwner(documentId: UUID, processingVersion: Int): Boolean =
        documentRepository.existsByIdAndStatusAndProcessingVersion(
            id = documentId,
            status = DocumentStatus.PROCESSING,
            processingVersion = processingVersion
        )

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun completeProcessing(
        documentId: UUID,
        processingVersion: Int,
        totalPages: Int,
        totalChunks: Int
    ): Boolean {
        val updated = documentRepository.markReadyIfVersionMatches(
            id = documentId,
            expectedVersion = processingVersion,
            totalPages = totalPages,
            totalChunks = totalChunks,
            processedAt = Instant.now()
        )
        return updated > 0
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun failProcessing(
        documentId: UUID,
        processingVersion: Int,
        rawErrorMessage: String
    ): Boolean {
        val safeMessage = sanitizeErrorMessage(rawErrorMessage)
        val updated = documentRepository.markFailedIfVersionMatches(
            id = documentId,
            expectedVersion = processingVersion,
            errorMessage = safeMessage,
            updatedAt = Instant.now()
        )
        return updated > 0
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun markFailedAfterDeleteRollback(
        documentId: UUID,
        rawErrorMessage: String
    ) {
        documentRepository.markFailedAfterDeleteRollback(
            id = documentId,
            errorMessage = sanitizeErrorMessage(rawErrorMessage),
            updatedAt = Instant.now()
        )
    }

    @Transactional(readOnly = true)
    fun findSnapshotsByStatus(status: DocumentStatus): List<RecoverableDocumentSnapshot> =
        documentRepository.findAllWithUserByStatus(status).mapNotNull { doc ->
            val docId = doc.id ?: return@mapNotNull null
            val ownerId = doc.user.id ?: return@mapNotNull null
            RecoverableDocumentSnapshot(
                documentId = docId,
                userId = ownerId,
                filePath = doc.filePath,
                processingVersion = doc.processingVersion,
                status = doc.status,
                sourceFormat = doc.sourceFormat
            )
        }

    private fun sanitizeErrorMessage(raw: String): String {
        val firstLine = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: "Document processing failed"
        return if (firstLine.length > MAX_ERROR_MESSAGE_LENGTH) {
            firstLine.substring(0, MAX_ERROR_MESSAGE_LENGTH)
        } else {
            firstLine
        }
    }

    companion object {
        private const val MAX_ERROR_MESSAGE_LENGTH = 500
    }
}
