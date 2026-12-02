package com.example.studymind_frontend.feature.document.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.feature.document.data.remote.CreateDocumentSummaryRequestDto
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryAiApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryResponseDto
import com.example.studymind_frontend.feature.document.domain.model.DocumentSummary
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
import com.example.studymind_frontend.feature.document.domain.repository.DocumentSummaryRepository
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DocumentSummaryRepositoryImpl @Inject constructor(
    private val summaryApi: DocumentSummaryApi,
    private val summaryAiApi: DocumentSummaryAiApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : DocumentSummaryRepository {

    override suspend fun getSummary(
        documentId: String,
        summaryType: SummaryType
    ): AppResult<DocumentSummary> = withContext(dispatchers.io) {
        safeApiCall(json = json, indeterminateOnTimeout = false) {
            summaryApi.getSummary(
                documentId = documentId,
                summaryType = summaryType.name
            )
        }.map { it.toDomain() }
    }

    override suspend fun generateSummary(
        documentId: String,
        summaryType: SummaryType,
        regenerate: Boolean
    ): AppResult<DocumentSummary> = withContext(dispatchers.io) {
        safeApiCall(json = json, indeterminateOnTimeout = true) {
            summaryAiApi.generateSummary(
                documentId = documentId,
                request = CreateDocumentSummaryRequestDto(
                    summaryType = summaryType.name,
                    regenerate = regenerate
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteSummary(
        documentId: String,
        summaryType: SummaryType?
    ): AppResult<Unit> = withContext(dispatchers.io) {
        safeEmptyApiCall(json = json) {
            summaryApi.deleteSummary(
                documentId = documentId,
                summaryType = summaryType?.name
            )
        }
    }

    private fun DocumentSummaryResponseDto.toDomain(): DocumentSummary = DocumentSummary(
        id = id,
        documentId = documentId,
        summaryType = SummaryType.fromRaw(summaryType),
        content = content,
        modelName = modelName,
        processingVersion = processingVersion,
        stale = stale,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
