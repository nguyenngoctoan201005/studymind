package com.studymind.backend.document.service

import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.document.dto.DocumentSummaryResponse
import com.studymind.backend.document.entity.DocumentSummary
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.document.repository.DocumentSummaryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

data class PreparedSummaryContext(
    val documentId: UUID,
    val userId: UUID,
    val documentTitle: String,
    val processingVersion: Int,
    val summaryType: SummaryType,
    val cachedSummary: DocumentSummaryResponse?
)

data class SummaryGenerationOutcome(
    val response: DocumentSummaryResponse,
    val createdNew: Boolean,
    val fromCache: Boolean
)

@Service
class DocumentSummaryPersistenceService(
    private val documentRepository: DocumentRepository,
    private val documentSummaryRepository: DocumentSummaryRepository
) {
    @Transactional(readOnly = true)
    fun prepareSummaryContext(
        userId: UUID,
        documentId: UUID,
        summaryType: SummaryType,
        regenerate: Boolean
    ): PreparedSummaryContext {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (document.status != DocumentStatus.READY) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_NOT_READY,
                message = "Document must be in READY status to summarize; current status is '${document.status}'"
            )
        }

        val existing = documentSummaryRepository.findByDocument_IdAndSummaryType(documentId, summaryType)
        val validCached = if (!regenerate && existing != null && existing.processingVersion == document.processingVersion) {
            toResponse(existing, document.processingVersion)
        } else {
            null
        }

        return PreparedSummaryContext(
            documentId = documentId,
            userId = userId,
            documentTitle = document.title,
            processingVersion = document.processingVersion,
            summaryType = summaryType,
            cachedSummary = validCached
        )
    }

    @Transactional
    fun saveGeneratedSummary(
        context: PreparedSummaryContext,
        content: String,
        modelName: String
    ): SummaryGenerationOutcome {
        val document = documentRepository.findByIdAndUserIdForUpdate(context.documentId, context.userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (document.status != DocumentStatus.READY || document.processingVersion != context.processingVersion) {
            throw BusinessException(
                errorCode = ErrorCode.DOCUMENT_SUMMARY_STALE,
                message = "Document status or processing version changed during summary generation; please retry"
            )
        }

        val trimmedContent = content.trim()
        val trimmedModel = modelName.trim().take(MAX_MODEL_NAME_LENGTH).ifEmpty { "openrouter-model" }

        val existing = documentSummaryRepository.findByDocument_IdAndSummaryType(
            context.documentId,
            context.summaryType
        )

        val (saved, createdNew) = if (existing != null) {
            existing.content = trimmedContent
            existing.modelName = trimmedModel
            existing.processingVersion = context.processingVersion
            documentSummaryRepository.saveAndFlush(existing) to false
        } else {
            val entity = DocumentSummary(
                document = document,
                summaryType = context.summaryType,
                content = trimmedContent,
                modelName = trimmedModel,
                processingVersion = context.processingVersion
            )
            documentSummaryRepository.saveAndFlush(entity) to true
        }

        return SummaryGenerationOutcome(
            response = toResponse(saved, document.processingVersion),
            createdNew = createdNew,
            fromCache = false
        )
    }

    @Transactional(readOnly = true)
    fun getSummary(
        userId: UUID,
        documentId: UUID,
        summaryType: SummaryType
    ): DocumentSummaryResponse {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        val summary = documentSummaryRepository.findByDocument_IdAndSummaryType(documentId, summaryType)
            ?: throw BusinessException(ErrorCode.DOCUMENT_SUMMARY_NOT_FOUND)

        return toResponse(summary, document.processingVersion)
    }

    @Transactional
    fun deleteSummary(
        userId: UUID,
        documentId: UUID,
        summaryType: SummaryType?
    ) {
        documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (summaryType != null) {
            val summary = documentSummaryRepository.findByDocument_IdAndSummaryType(documentId, summaryType)
                ?: throw BusinessException(ErrorCode.DOCUMENT_SUMMARY_NOT_FOUND)
            documentSummaryRepository.delete(summary)
            documentSummaryRepository.flush()
        } else {
            val summaries = documentSummaryRepository.findAllByDocument_Id(documentId)
            if (summaries.isEmpty()) {
                throw BusinessException(ErrorCode.DOCUMENT_SUMMARY_NOT_FOUND)
            }
            documentSummaryRepository.deleteAll(summaries)
            documentSummaryRepository.flush()
        }
    }

    private fun toResponse(
        summary: DocumentSummary,
        currentDocumentVersion: Int
    ): DocumentSummaryResponse {
        val now = Instant.now()
        return DocumentSummaryResponse(
            id = requireNotNull(summary.id) { "DocumentSummary ID must not be null" },
            documentId = requireNotNull(summary.document.id) { "Document ID must not be null" },
            summaryType = summary.summaryType,
            content = summary.content,
            modelName = summary.modelName,
            processingVersion = summary.processingVersion,
            stale = summary.processingVersion != currentDocumentVersion,
            createdAt = summary.createdAt ?: now,
            updatedAt = summary.updatedAt ?: now
        )
    }

    companion object {
        private const val MAX_MODEL_NAME_LENGTH = 150
    }
}
