package com.example.studymind_frontend.feature.document.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.parseErrorResponse
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.core.storage.PdfCacheManager
import com.example.studymind_frontend.feature.document.data.paging.DocumentPagingSource
import com.example.studymind_frontend.feature.document.data.paging.toDomain
import com.example.studymind_frontend.feature.document.data.remote.AssignDocumentSubjectRequestDto
import com.example.studymind_frontend.feature.document.data.remote.ContentDispositionParser
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.remote.ProgressRequestBody
import com.example.studymind_frontend.feature.document.data.remote.UpdateDocumentRequestDto
import com.example.studymind_frontend.feature.document.data.remote.UpdateReadingProgressRequestDto
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.model.DocumentExtractedPage
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentPagesData
import com.example.studymind_frontend.feature.document.domain.model.DocumentProcessingTicket
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentSourceFormat
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatusSnapshot
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import com.example.studymind_frontend.feature.document.domain.model.SubjectFilter
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DocumentRepositoryImpl @Inject constructor(
    private val documentApi: DocumentApi,
    private val pdfCacheManager: PdfCacheManager,
    private val tokenStorage: TokenStorage,
    private val pdfDeviceSaver: PdfDeviceSaver,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : DocumentRepository {

    override fun observeDocumentsPaged(query: DocumentQuery): Flow<PagingData<DocumentItem>> =
        Pager(
            config = PagingConfig(
                pageSize = AppConfig.DEFAULT_PAGE_SIZE,
                initialLoadSize = AppConfig.DEFAULT_PAGE_SIZE,
                enablePlaceholders = false
            ),
            pagingSourceFactory = {
                DocumentPagingSource(
                    documentApi = documentApi,
                    json = json,
                    query = query
                )
            }
        ).flow

    override suspend fun getDocumentsForPicker(query: DocumentQuery): AppResult<List<DocumentItem>> =
        withContext(dispatchers.io) {
            val subjectId = (query.subjectFilter as? SubjectFilter.BySubject)?.subjectId
            val uncategorized = query.subjectFilter is SubjectFilter.Uncategorized
            safeApiCall(json) {
                documentApi.listDocuments(
                    page = 0,
                    size = AppConfig.MAX_PAGE_SIZE,
                    keyword = query.keyword.trim().takeIf { it.isNotEmpty() },
                    status = query.statusFilter?.name,
                    subjectId = subjectId,
                    uncategorized = uncategorized,
                    sort = query.sort.apiValue
                )
            }.map { page -> page.content.map { it.toDomain() } }
        }

    override suspend fun uploadPdf(
        payload: PdfUploadPayload,
        onProgress: (Float) -> Unit
    ): AppResult<DocumentUploadOutcome> = withContext(dispatchers.io) {
        val rawFileName = payload.fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        val detectedFormat = DocumentSourceFormat.fromFileName(rawFileName)
            ?: DocumentSourceFormat.fromMimeType(payload.mimeType)
        val safeFileName = when {
            rawFileName.isBlank() -> "document${(detectedFormat ?: DocumentSourceFormat.PDF).extension}"
            DocumentSourceFormat.fromFileName(rawFileName) != null -> rawFileName
            detectedFormat != null -> "$rawFileName${detectedFormat.extension}"
            else -> rawFileName
        }

        val resolvedMime = when {
            detectedFormat != null -> detectedFormat.mimeType
            !payload.mimeType.isNullOrBlank() -> payload.mimeType
            else -> DocumentSourceFormat.PDF.mimeType
        }
        val uploadMediaType = runCatching { resolvedMime.toMediaType() }
            .getOrDefault(ProgressRequestBody.PDF_MEDIA_TYPE)

        val fileBody = ProgressRequestBody(
            contentLengthBytes = payload.sizeBytes,
            mediaType = uploadMediaType,
            openStream = payload.openStream,
            onProgress = { written, total ->
                val fraction = if (total > 0L) {
                    (written.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                onProgress(fraction)
            }
        )

        val filePart = MultipartBody.Part.createFormData(
            name = "file",
            filename = safeFileName,
            body = fileBody
        )
        val titleBody = payload.title
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.toRequestBody("text/plain; charset=UTF-8".toMediaType())

        val uploadResult = safeApiCall(json) {
            documentApi.uploadDocument(file = filePart, title = titleBody)
        }.map { it.toDomain() }

        when (uploadResult) {
            is AppResult.Error -> uploadResult
            is AppResult.Success -> {
                val uploadedDoc = uploadResult.data
                val targetSubjectId = payload.subjectId
                if (targetSubjectId == null) {
                    AppResult.Success(DocumentUploadOutcome.Completed(uploadedDoc))
                } else {
                    when (val assignResult = assignDocumentSubject(uploadedDoc.id, targetSubjectId)) {
                        is AppResult.Success ->
                            AppResult.Success(DocumentUploadOutcome.Completed(assignResult.data))
                        is AppResult.Error ->
                            AppResult.Success(
                                DocumentUploadOutcome.UploadedButSubjectAssignFailed(
                                    document = uploadedDoc,
                                    targetSubjectId = targetSubjectId,
                                    assignError = assignResult.error
                                )
                            )
                    }
                }
            }
        }
    }

    override suspend fun getDocumentDetail(id: String): AppResult<DocumentItem> =
        withContext(dispatchers.io) {
            safeApiCall(json) { documentApi.getDocumentDetail(id) }.map { it.toDomain() }
        }

    override suspend fun getDocumentPages(documentId: String): AppResult<DocumentPagesData> =
        withContext(dispatchers.io) {
            safeApiCall(json) { documentApi.getDocumentPages(documentId) }.map { dto ->
                DocumentPagesData(
                    documentId = dto.documentId,
                    title = dto.title,
                    sourceFormat = DocumentSourceFormat.fromRaw(dto.sourceFormat),
                    totalPages = dto.totalPages,
                    pages = dto.pages.map { p ->
                        DocumentExtractedPage(
                            pageNumber = p.pageNumber,
                            pageTitle = p.pageTitle,
                            content = p.content
                        )
                    }
                )
            }
        }

    override suspend fun renameDocument(id: String, newTitle: String): AppResult<DocumentItem> =
        withContext(dispatchers.io) {
            safeApiCall(json) {
                documentApi.updateDocument(
                    id = id,
                    request = UpdateDocumentRequestDto(title = newTitle.trim())
                )
            }.map { it.toDomain() }
        }

    override suspend fun assignDocumentSubject(
        id: String,
        subjectId: String?
    ): AppResult<DocumentItem> = withContext(dispatchers.io) {
        safeApiCall(json) {
            documentApi.assignDocumentSubject(
                id = id,
                request = AssignDocumentSubjectRequestDto(subjectId = subjectId)
            )
        }.map { it.toDomain() }
    }

    override suspend fun updateReadingProgress(
        id: String,
        lastReadPage: Int
    ): AppResult<DocumentItem> = withContext(dispatchers.io) {
        safeApiCall(json) {
            documentApi.updateReadingProgress(
                id = id,
                request = UpdateReadingProgressRequestDto(lastReadPage = lastReadPage)
            )
        }.map { it.toDomain() }
    }

    override suspend fun getDocumentStatus(id: String): AppResult<DocumentStatusSnapshot> =
        withContext(dispatchers.io) {
            safeApiCall(json) { documentApi.getDocumentStatus(id) }.map { dto ->
                DocumentStatusSnapshot(
                    documentId = dto.documentId,
                    status = DocumentStatus.fromRaw(dto.status),
                    errorMessage = dto.errorMessage,
                    totalPages = dto.totalPages,
                    totalChunks = dto.totalChunks,
                    processingVersion = dto.processingVersion,
                    processedAt = dto.processedAt,
                    updatedAt = dto.updatedAt
                )
            }
        }

    override suspend fun triggerProcess(id: String): AppResult<DocumentProcessingTicket> =
        withContext(dispatchers.io) {
            safeApiCall(json) { documentApi.processDocument(id) }.map { dto ->
                DocumentProcessingTicket(
                    documentId = dto.documentId,
                    status = DocumentStatus.fromRaw(dto.status),
                    processingVersion = dto.processingVersion
                )
            }
        }

    override suspend fun retryProcessing(id: String): AppResult<DocumentProcessingTicket> =
        withContext(dispatchers.io) {
            safeApiCall(json) { documentApi.retryDocumentProcessing(id) }.map { dto ->
                DocumentProcessingTicket(
                    documentId = dto.documentId,
                    status = DocumentStatus.fromRaw(dto.status),
                    processingVersion = dto.processingVersion
                )
            }
        }

    override suspend fun deleteDocument(id: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            val result = safeEmptyApiCall(json) { documentApi.deleteDocument(id) }
            if (result is AppResult.Success) {
                pdfCacheManager.evictDocument(id)
            }
            result
        }

    override suspend fun getOrFetchPreviewPdf(
        documentId: String,
        processingVersion: Int,
        forceRefresh: Boolean,
        onProgress: (Float) -> Unit
    ): AppResult<File> = withContext(dispatchers.io) {
        val activeUserId = tokenStorage.getActiveUserId()
        if (!forceRefresh) {
            val cached = pdfCacheManager.getCachedPdf(
                documentId = documentId,
                processingVersion = processingVersion,
                userId = activeUserId
            )
            if (cached != null) {
                onProgress(1f)
                return@withContext AppResult.Success(cached)
            }
        }

        val targetFile = pdfCacheManager.targetPdfFile(
            documentId = documentId,
            processingVersion = processingVersion,
            userId = activeUserId
        )
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")

        try {
            val response = documentApi.previewDocument(id = documentId)
            if (!response.isSuccessful) {
                return@withContext AppResult.Error(parseErrorResponse(response, json))
            }

            val body = response.body()
                ?: return@withContext AppResult.Error(
                    AppError.Api(
                        httpStatus = response.code(),
                        errorCode = ApiErrorCode.FILE_NOT_FOUND,
                        rawCode = ApiErrorCode.FILE_NOT_FOUND.code,
                        rawMessage = "Empty PDF preview stream"
                    )
                )

            val totalBytes = body.contentLength()
            body.use { responseBody ->
                responseBody.byteStream().use { input ->
                    tempFile.outputStream().use { output ->
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        var bytesReadTotal = 0L
                        onProgress(0f)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            bytesReadTotal += read
                            if (totalBytes > 0L) {
                                onProgress((bytesReadTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (tempFile.length() <= 0L) {
                tempFile.delete()
                return@withContext AppResult.Error(
                    AppError.Api(
                        httpStatus = 404,
                        errorCode = ApiErrorCode.FILE_NOT_FOUND,
                        rawCode = ApiErrorCode.FILE_NOT_FOUND.code,
                        rawMessage = "Downloaded PDF preview was empty"
                    )
                )
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            pdfCacheManager.trimToMaxSize()
            onProgress(1f)
            AppResult.Success(targetFile)
        } catch (ce: CancellationException) {
            tempFile.delete()
            throw ce
        } catch (ste: SocketTimeoutException) {
            tempFile.delete()
            AppResult.Error(AppError.Timeout(rawMessage = ste.message, cause = ste))
        } catch (ioe: IOException) {
            tempFile.delete()
            AppResult.Error(AppError.Network(rawMessage = ioe.message, cause = ioe))
        } catch (t: Throwable) {
            tempFile.delete()
            AppResult.Error(AppError.Unknown(rawMessage = t.message, cause = t))
        }
    }

    override suspend fun downloadPdfToDevice(
        documentId: String,
        fallbackFileName: String
    ): AppResult<DownloadedPdfResult> = withContext(dispatchers.io) {
        try {
            val response = documentApi.downloadDocument(id = documentId)
            if (!response.isSuccessful) {
                return@withContext AppResult.Error(parseErrorResponse(response, json))
            }

            val body = response.body()
                ?: return@withContext AppResult.Error(
                    AppError.Api(
                        httpStatus = response.code(),
                        errorCode = ApiErrorCode.FILE_NOT_FOUND,
                        rawCode = ApiErrorCode.FILE_NOT_FOUND.code,
                        rawMessage = "Empty download stream"
                    )
                )

            val responseContentType = response.headers()["Content-Type"]
                ?.substringBefore(';')
                ?.trim()
            val resolvedFileName = ContentDispositionParser.extractFileName(
                contentDisposition = response.headers()["Content-Disposition"],
                fallback = fallbackFileName,
                contentType = responseContentType
            )
            val resolvedMimeType = DocumentSourceFormat.fromMimeType(responseContentType)?.mimeType
                ?: DocumentSourceFormat.fromFileName(resolvedFileName)?.mimeType
                ?: responseContentType?.takeIf { it.isNotBlank() }
                ?: DocumentSourceFormat.PDF.mimeType

            val savedResult = body.use { responseBody ->
                responseBody.byteStream().use { stream ->
                    pdfDeviceSaver.savePdfStream(
                        fileName = resolvedFileName,
                        inputStream = stream,
                        mimeType = resolvedMimeType
                    )
                }
            }
            AppResult.Success(savedResult)
        } catch (ce: CancellationException) {
            throw ce
        } catch (ste: SocketTimeoutException) {
            AppResult.Error(AppError.Timeout(rawMessage = ste.message, cause = ste))
        } catch (ioe: IOException) {
            AppResult.Error(AppError.Network(rawMessage = ioe.message, cause = ioe))
        } catch (t: Throwable) {
            AppResult.Error(AppError.Unknown(rawMessage = t.message, cause = t))
        }
    }

    companion object {
        private const val STREAM_BUFFER_SIZE = 16 * 1024
    }
}
