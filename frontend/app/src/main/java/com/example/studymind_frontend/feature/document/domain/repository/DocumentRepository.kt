package com.example.studymind_frontend.feature.document.domain.repository

import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentPagesData
import com.example.studymind_frontend.feature.document.domain.model.DocumentProcessingTicket
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatusSnapshot
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import kotlinx.coroutines.flow.Flow
import java.io.File

interface DocumentRepository {
    fun observeDocumentsPaged(query: DocumentQuery): Flow<PagingData<DocumentItem>>

    /**
     * Loads up to 100 documents matching [query] for multi-document picker sheets (BS05 / BS06).
     */
    suspend fun getDocumentsForPicker(query: DocumentQuery): AppResult<List<DocumentItem>>

    suspend fun uploadPdf(
        payload: PdfUploadPayload,
        onProgress: (Float) -> Unit
    ): AppResult<DocumentUploadOutcome>

    suspend fun getDocumentDetail(id: String): AppResult<DocumentItem>

    suspend fun getDocumentPages(documentId: String): AppResult<DocumentPagesData> =
        AppResult.Error(AppError.Unknown())

    suspend fun renameDocument(id: String, newTitle: String): AppResult<DocumentItem>

    suspend fun assignDocumentSubject(id: String, subjectId: String?): AppResult<DocumentItem>

    suspend fun updateReadingProgress(id: String, lastReadPage: Int): AppResult<DocumentItem>

    suspend fun getDocumentStatus(id: String): AppResult<DocumentStatusSnapshot>

    suspend fun triggerProcess(id: String): AppResult<DocumentProcessingTicket>

    suspend fun retryProcessing(id: String): AppResult<DocumentProcessingTicket>

    suspend fun deleteDocument(id: String): AppResult<Unit>

    /**
     * Streams GET /documents/{id}/preview into account-scoped PdfCacheManager (or returns cache hit).
     */
    suspend fun getOrFetchPreviewPdf(
        documentId: String,
        processingVersion: Int,
        forceRefresh: Boolean = false,
        onProgress: (Float) -> Unit = {}
    ): AppResult<File>

    /**
     * Streams GET /documents/{id}/download onto the device's Downloads storage,
     * preserving RFC 5987 UTF-8 filename from Content-Disposition.
     */
    suspend fun downloadPdfToDevice(
        documentId: String,
        fallbackFileName: String
    ): AppResult<DownloadedPdfResult>
}
