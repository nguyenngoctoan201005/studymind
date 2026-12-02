package com.example.studymind_frontend.feature.document.domain.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.document.domain.model.DocumentSummary
import com.example.studymind_frontend.feature.document.domain.model.SummaryType

interface DocumentSummaryRepository {
    /**
     * Read-only DB query (GET /documents/{id}/summary?summaryType=...). Never invokes the LLM.
     */
    suspend fun getSummary(documentId: String, summaryType: SummaryType): AppResult<DocumentSummary>

    /**
     * Generates or regenerates an AI summary (POST /documents/{id}/summary).
     * Runs on @AiRetrofit with retryOnConnectionFailure = false and flags Timeout as indeterminate.
     */
    suspend fun generateSummary(
        documentId: String,
        summaryType: SummaryType,
        regenerate: Boolean
    ): AppResult<DocumentSummary>

    /**
     * Deletes a specific summary type or all summaries when [summaryType] is null.
     */
    suspend fun deleteSummary(
        documentId: String,
        summaryType: SummaryType?
    ): AppResult<Unit>
}
