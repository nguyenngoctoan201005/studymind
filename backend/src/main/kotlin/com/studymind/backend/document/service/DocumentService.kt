package com.studymind.backend.document.service

import com.studymind.backend.ai.vectorstore.VectorStoreService
import com.studymind.backend.analytics.service.StudyAnalyticsService
import com.studymind.backend.common.exception.BusinessException
import com.studymind.backend.common.exception.ErrorCode
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.dto.AssignDocumentSubjectRequest
import com.studymind.backend.document.dto.DocumentPageResponse
import com.studymind.backend.document.dto.DocumentPagesResponse
import com.studymind.backend.document.dto.DocumentResponse
import com.studymind.backend.document.dto.DocumentStatusResponse
import com.studymind.backend.document.dto.UpdateDocumentRequest
import com.studymind.backend.document.dto.UpdateReadingProgressRequest
import com.studymind.backend.document.entity.Document
import com.studymind.backend.document.enums.DocumentSourceFormat
import com.studymind.backend.document.enums.DocumentStatus
import com.studymind.backend.document.mapper.DocumentMapper
import com.studymind.backend.document.repository.DocumentExtractedPageRepository
import com.studymind.backend.document.repository.DocumentRepository
import com.studymind.backend.storage.service.FileStorageService
import com.studymind.backend.storage.service.StoredFile
import com.studymind.backend.subject.repository.SubjectRepository
import com.studymind.backend.user.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.core.io.Resource
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.multipart.MultipartFile
import java.io.IOException
import java.time.Instant
import java.util.UUID

data class DocumentFileDownload(
    val resource: Resource,
    val fileName: String,
    val contentLength: Long,
    val contentType: String = StoredFile.PDF_CONTENT_TYPE
)

@Service
class DocumentService(
    private val documentRepository: DocumentRepository,
    private val documentExtractedPageRepository: DocumentExtractedPageRepository,
    private val subjectRepository: SubjectRepository,
    private val userRepository: UserRepository,
    private val fileStorageService: FileStorageService,
    private val documentMapper: DocumentMapper,
    private val vectorStoreService: VectorStoreService,
    private val processingStateService: DocumentProcessingStateService,
    private val studyAnalyticsService: StudyAnalyticsService,
    private val eventPublisher: ApplicationEventPublisher
) {
    private val log = LoggerFactory.getLogger(DocumentService::class.java)

    @Transactional
    fun uploadDocument(
        userId: UUID,
        file: MultipartFile,
        title: String?
    ): DocumentResponse {
        // Validate explicit title before touching disk storage to avoid unnecessary I/O or orphan files.
        validateExplicitTitle(title)

        val storedFile = fileStorageService.storeDocument(
            file = file,
            subDirectory = userId.toString()
        )

        var rollbackCleanupRegistered = false
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCompletion(status: Int) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        cleanupStoredFileQuietly(storedFile.relativePath)
                    }
                }
            })
            rollbackCleanupRegistered = true
        }

        val sanitizedFileName = sanitizeOriginalFileName(file.originalFilename, storedFile.sourceFormat)
        val resolvedTitle = resolveUploadTitle(title, sanitizedFileName)

        val savedDocument = try {
            val document = Document(
                user = userRepository.getReferenceById(userId),
                title = resolvedTitle,
                fileName = sanitizedFileName,
                filePath = storedFile.relativePath,
                fileSize = storedFile.fileSize,
                contentType = storedFile.contentType,
                sourceFormat = storedFile.sourceFormat,
                status = DocumentStatus.UPLOADED,
                totalPages = storedFile.pageCount,
                totalChunks = 0,
                processingVersion = 1
            )
            documentRepository.saveAndFlush(document)
        } catch (ex: Throwable) {
            if (!rollbackCleanupRegistered) {
                cleanupStoredFileQuietly(storedFile.relativePath)
            }
            throw ex
        }

        val savedId = requireNotNull(savedDocument.id) { "Saved document ID must not be null" }

        eventPublisher.publishEvent(DocumentUploadedEvent(documentId = savedId, userId = userId))

        log.info(
            "Uploaded document id={} userId={} sizeBytes={} pages={}",
            savedId,
            userId,
            savedDocument.fileSize,
            savedDocument.totalPages
        )

        return documentMapper.toResponse(savedDocument)
    }

    @Transactional(readOnly = true)
    fun listDocuments(
        userId: UUID,
        page: Int = DEFAULT_PAGE,
        size: Int = DEFAULT_SIZE,
        keyword: String? = null,
        statusRaw: String? = null,
        subjectId: UUID? = null,
        uncategorized: Boolean = false,
        sortRaw: String? = null
    ): PageResponse<DocumentResponse> {
        validatePagination(page, size)
        if (subjectId != null && uncategorized) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_REQUEST,
                message = "Cannot filter by both 'subjectId' and 'uncategorized=true' at the same time"
            )
        }
        if (subjectId != null && !subjectRepository.existsByIdAndUser_Id(subjectId, userId)) {
            throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)
        }

        val status = parseStatusFilter(statusRaw)
        val sort = parseSort(sortRaw)
        val escapedKeyword = buildLikePattern(keyword)

        val pageable = PageRequest.of(page, size, sort)
        val pageResult = documentRepository.searchUserDocuments(
            userId = userId,
            status = status,
            subjectId = subjectId,
            uncategorizedOnly = uncategorized,
            escapedKeyword = escapedKeyword,
            pageable = pageable
        )

        return PageResponse.from(pageResult.map(documentMapper::toResponse))
    }

    @Transactional
    fun assignDocumentSubject(
        userId: UUID,
        documentId: UUID,
        request: AssignDocumentSubjectRequest
    ): DocumentResponse {
        val document = documentRepository.findDetailByIdAndUserId(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        val targetSubject = if (request.subjectId != null) {
            subjectRepository.findByIdAndUser_Id(request.subjectId, userId)
                ?: throw BusinessException(ErrorCode.SUBJECT_NOT_FOUND)
        } else {
            null
        }

        document.subject = targetSubject
        val saved = documentRepository.saveAndFlush(document)

        log.info("Assigned subjectId={} to documentId={} userId={}", targetSubject?.id, documentId, userId)
        return documentMapper.toResponse(saved)
    }

    @Transactional(readOnly = true)
    fun getDocumentDetail(
        userId: UUID,
        documentId: UUID
    ): DocumentResponse {
        val document = documentRepository.findDetailByIdAndUserId(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
        return documentMapper.toResponse(document)
    }

    @Transactional(readOnly = true)
    fun getDocumentPages(
        userId: UUID,
        documentId: UUID
    ): DocumentPagesResponse {
        val document = documentRepository.findDetailByIdAndUserId(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
        val storedPages = documentExtractedPageRepository
            .findAllByDocument_IdAndProcessingVersionOrderByPageNumberAsc(
                documentId = documentId,
                processingVersion = document.processingVersion
            )
            .map { page ->
                DocumentPageResponse(
                    pageNumber = page.pageNumber,
                    pageTitle = page.pageTitle,
                    content = page.content
                )
            }
        return DocumentPagesResponse(
            documentId = requireNotNull(document.id),
            title = document.title,
            sourceFormat = document.sourceFormat,
            totalPages = document.totalPages ?: storedPages.size,
            pages = storedPages
        )
    }

    @Transactional
    fun updateDocument(
        userId: UUID,
        documentId: UUID,
        request: UpdateDocumentRequest
    ): DocumentResponse {
        val document = documentRepository.findDetailByIdAndUserId(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (request.title != null) {
            val cleanedTitle = sanitizeText(request.title)
            if (cleanedTitle.isEmpty()) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not be blank")
                )
            }
            if (cleanedTitle.length > MAX_TITLE_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not exceed $MAX_TITLE_LENGTH characters")
                )
            }
            document.title = cleanedTitle
        }

        val saved = documentRepository.saveAndFlush(document)
        studyAnalyticsService.recordReadingProgressActivity(userId)
        return documentMapper.toResponse(saved)
    }

    @Transactional
    fun updateReadingProgress(
        userId: UUID,
        documentId: UUID,
        request: UpdateReadingProgressRequest
    ): DocumentResponse {
        val document = documentRepository.findDetailByIdAndUserId(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        val totalPages = document.totalPages
        if (request.lastReadPage < 1) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("lastReadPage" to "lastReadPage must be at least 1")
            )
        }
        if (totalPages != null && totalPages > 0 && request.lastReadPage > totalPages) {
            throw BusinessException(
                errorCode = ErrorCode.VALIDATION_ERROR,
                message = "Validation failed",
                fieldErrors = mapOf("lastReadPage" to "lastReadPage must not exceed totalPages ($totalPages)")
            )
        }

        document.lastReadPage = request.lastReadPage
        document.maxReadPage = maxOf(document.maxReadPage, request.lastReadPage)
        document.lastOpenedAt = Instant.now()

        val saved = documentRepository.saveAndFlush(document)
        studyAnalyticsService.recordReadingProgressActivity(userId)
        return documentMapper.toResponse(saved)
    }

    @Transactional(readOnly = true)
    fun loadDocumentFile(
        userId: UUID,
        documentId: UUID
    ): DocumentFileDownload {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        val resource = fileStorageService.loadAsResource(document.filePath)
        val contentLength = try {
            resource.contentLength()
        } catch (ex: IOException) {
            throw BusinessException(ErrorCode.STORAGE_ERROR, "Failed to determine file size", cause = ex)
        }

        val sourceFormat = document.sourceFormat
        return DocumentFileDownload(
            resource = resource,
            fileName = sanitizeOriginalFileName(document.fileName, sourceFormat),
            contentLength = contentLength,
            contentType = resolveDownloadContentType(document.contentType, sourceFormat)
        )
    }

    @Transactional(readOnly = true)
    fun getDocumentStatus(
        userId: UUID,
        documentId: UUID
    ): DocumentStatusResponse {
        val document = documentRepository.findByIdAndUser_Id(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)
        return documentMapper.toStatusResponse(document)
    }

    @Transactional
    fun deleteDocument(
        userId: UUID,
        documentId: UUID
    ) {
        val document = documentRepository.findByIdAndUserIdForUpdate(documentId, userId)
            ?: throw BusinessException(ErrorCode.DOCUMENT_NOT_FOUND)

        if (document.status == DocumentStatus.PROCESSING) {
            throw BusinessException(ErrorCode.DOCUMENT_PROCESSING_CONFLICT)
        }

        val wasReadyOrIndexed = document.status == DocumentStatus.READY || document.totalChunks > 0
        val vectorsDeleted = ensureSafeToDeleteVectors(document, userId)

        val originalPath = document.filePath
        val stagedPath = fileStorageService.stageForDeletion(originalPath)
        if (stagedPath == null) {
            log.warn("Physical file already missing during delete for documentId={}", documentId)
        }

        var synchronizationRegistered = false
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCompletion(status: Int) {
                    if (status == TransactionSynchronization.STATUS_COMMITTED) {
                        if (stagedPath != null) {
                            purgeStagedFileQuietly(stagedPath, documentId)
                        }
                    } else {
                        if (stagedPath != null) {
                            restoreStagedFileQuietly(stagedPath, originalPath, documentId)
                        }
                        if (vectorsDeleted && wasReadyOrIndexed) {
                            compensateDeletedVectorsAfterDbRollback(documentId)
                        }
                    }
                }
            })
            synchronizationRegistered = true
        }

        try {
            documentRepository.delete(document)
            documentRepository.flush()
        } catch (ex: Throwable) {
            if (!synchronizationRegistered) {
                if (stagedPath != null) {
                    restoreStagedFileQuietly(stagedPath, originalPath, documentId)
                }
                if (vectorsDeleted && wasReadyOrIndexed) {
                    compensateDeletedVectorsAfterDbRollback(documentId)
                }
            }
            throw ex
        }

        if (stagedPath != null && !synchronizationRegistered) {
            purgeStagedFileQuietly(stagedPath, documentId)
        }

        log.info("Deleted document id={} userId={} vectorsDeleted={}", documentId, userId, vectorsDeleted)
    }

    protected fun ensureSafeToDeleteVectors(document: Document, userId: UUID): Boolean {
        val mayHaveVectors = document.status == DocumentStatus.READY ||
            document.status == DocumentStatus.FAILED ||
            document.totalChunks > 0 ||
            document.processingVersion > 1

        if (!mayHaveVectors) {
            return false
        }

        val docId = requireNotNull(document.id) { "Document ID must not be null" }
        vectorStoreService.deleteDocumentVectors(docId, userId)
        return true
    }

    private fun compensateDeletedVectorsAfterDbRollback(documentId: UUID) {
        try {
            processingStateService.markFailedAfterDeleteRollback(
                documentId = documentId,
                rawErrorMessage = "Document vectors were removed during a rolled-back delete. Please retry processing."
            )
            log.warn("Compensated rolled-back delete by marking documentId={} as FAILED", documentId)
        } catch (ex: Exception) {
            log.error(
                "Failed to mark documentId={} as FAILED after delete rollback with deleted vectors",
                documentId,
                ex
            )
        }
    }

    private fun validatePagination(page: Int, size: Int) {
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_PAGINATION,
                message = "Invalid pagination parameters: page must be >= 0 and size must be between 1 and $MAX_PAGE_SIZE"
            )
        }
    }

    private fun parseStatusFilter(statusRaw: String?): DocumentStatus? {
        if (statusRaw.isNullOrBlank()) return null
        val normalized = statusRaw.trim().uppercase()
        return DocumentStatus.entries.firstOrNull { it.name == normalized }
            ?: throw BusinessException(
                errorCode = ErrorCode.INVALID_DOCUMENT_STATUS,
                message = "Invalid document status '$statusRaw'. Allowed values: ${
                    DocumentStatus.entries.joinToString(", ") { it.name }
                }"
            )
    }

    private fun parseSort(sortRaw: String?): Sort {
        val effective = sortRaw?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_SORT
        val parts = effective.split(",")
        if (parts.size > 2) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort parameter '$effective'. Expected format: field,(asc|desc)"
            )
        }

        val field = parts[0].trim()
        if (field !in ALLOWED_SORT_FIELDS) {
            throw BusinessException(
                errorCode = ErrorCode.INVALID_SORT_FIELD,
                message = "Invalid sort field '$field'. Allowed fields: ${ALLOWED_SORT_FIELDS.joinToString(", ")}"
            )
        }

        val direction = if (parts.size == 2) {
            when (parts[1].trim().lowercase()) {
                "asc" -> Sort.Direction.ASC
                "desc" -> Sort.Direction.DESC
                else -> throw BusinessException(
                    errorCode = ErrorCode.INVALID_SORT_FIELD,
                    message = "Invalid sort direction '${parts[1].trim()}'. Allowed values: asc, desc"
                )
            }
        } else {
            Sort.Direction.DESC
        }

        return Sort.by(
            Sort.Order(direction, field),
            Sort.Order(direction, "id")
        )
    }

    private fun buildLikePattern(keyword: String?): String? {
        val trimmed = keyword?.trim()
        if (trimmed.isNullOrEmpty()) return null
        val escaped = trimmed
            .lowercase()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }

    private fun validateExplicitTitle(rawTitle: String?) {
        if (!rawTitle.isNullOrBlank()) {
            val cleaned = sanitizeText(rawTitle)
            if (cleaned.length > MAX_TITLE_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not exceed $MAX_TITLE_LENGTH characters")
                )
            }
        }
    }

    private fun resolveUploadTitle(rawTitle: String?, sanitizedFileName: String): String {
        if (!rawTitle.isNullOrBlank()) {
            val cleaned = sanitizeText(rawTitle)
            if (cleaned.length > MAX_TITLE_LENGTH) {
                throw BusinessException(
                    errorCode = ErrorCode.VALIDATION_ERROR,
                    message = "Validation failed",
                    fieldErrors = mapOf("title" to "Title must not exceed $MAX_TITLE_LENGTH characters")
                )
            }
            if (cleaned.isNotEmpty()) {
                return cleaned
            }
        }

        val withoutExtension = sanitizedFileName
            .replace(Regex("(?i)\\.(pdf|pptx|docx)$"), "")
            .trim()
        return if (withoutExtension.isEmpty()) {
            DEFAULT_DOCUMENT_TITLE
        } else {
            withoutExtension.take(MAX_TITLE_LENGTH).trim().ifEmpty { DEFAULT_DOCUMENT_TITLE }
        }
    }

    private fun sanitizeOriginalFileName(
        rawName: String?,
        sourceFormat: DocumentSourceFormat = DocumentSourceFormat.PDF
    ): String {
        val ext = sourceFormat.extension
        val defaultName = "document$ext"
        if (rawName.isNullOrBlank()) return defaultName
        val baseName = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .filter { ch -> ch >= ' ' && ch != '\u007F' && ch !in FORBIDDEN_FILENAME_CHARS }
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimStart('.')
            .trim()

        if (baseName.isEmpty()) return defaultName

        val withExtension = if (baseName.lowercase().endsWith(ext)) {
            baseName
        } else {
            "$baseName$ext"
        }

        val stemWithoutExt = withExtension.dropLast(ext.length).trim()
        if (stemWithoutExt.isEmpty()) return defaultName

        return if (withExtension.length <= MAX_FILE_NAME_LENGTH) {
            withExtension
        } else {
            val truncatedStem = stemWithoutExt.take(MAX_FILE_NAME_LENGTH - ext.length).trimEnd()
            if (truncatedStem.isEmpty()) defaultName else "$truncatedStem$ext"
        }
    }

    /**
     * Returns the stored MIME type when it is consistent with the document's source format,
     * otherwise falls back to the canonical MIME type of that format (never forces PDF for Office files).
     */
    private fun resolveDownloadContentType(
        storedContentType: String?,
        sourceFormat: DocumentSourceFormat
    ): String {
        val normalized = storedContentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return if (normalized == sourceFormat.mimeType) normalized else sourceFormat.mimeType
    }

    private fun sanitizeText(raw: String): String =
        raw.filter { ch -> ch >= ' ' && ch != '\u007F' }.trim()

    private fun cleanupStoredFileQuietly(relativePath: String) {
        try {
            fileStorageService.delete(relativePath)
        } catch (ex: Exception) {
            log.error("Failed to cleanup rolled-back uploaded file", ex)
        }
    }

    private fun purgeStagedFileQuietly(stagedPath: String, documentId: UUID) {
        try {
            val purged = fileStorageService.purgeStagedFile(stagedPath)
            if (!purged) {
                log.error("Post-commit purge did not find staged file for documentId={}", documentId)
            }
        } catch (ex: Exception) {
            log.error("Post-commit staged file purge failed for documentId={}", documentId, ex)
        }
    }

    private fun restoreStagedFileQuietly(stagedPath: String, originalPath: String, documentId: UUID) {
        try {
            fileStorageService.restoreStagedFile(stagedPath, originalPath)
        } catch (ex: Exception) {
            log.error("Failed to restore staged file after rollback for documentId={}", documentId, ex)
        }
    }

    companion object {
        const val DEFAULT_PAGE = 0
        const val DEFAULT_SIZE = 20
        const val MAX_PAGE_SIZE = 100
        const val DEFAULT_SORT = "createdAt,desc"
        const val MAX_TITLE_LENGTH = 255
        const val MAX_FILE_NAME_LENGTH = 255
        const val DEFAULT_FILE_NAME = "document.pdf"
        const val DEFAULT_DOCUMENT_TITLE = "Untitled Document"

        private val ALLOWED_SORT_FIELDS = setOf("title", "createdAt", "updatedAt", "fileSize")
        private val FORBIDDEN_FILENAME_CHARS = setOf('"', ';', '<', '>', '|', ':', '*', '?')
    }
}
