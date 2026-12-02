
package com.studymind.backend.document.repository

import com.studymind.backend.document.entity.DocumentSummary
import com.studymind.backend.document.enums.SummaryType
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface DocumentSummaryRepository :
    JpaRepository<DocumentSummary, UUID> {
    fun findByDocument_IdAndSummaryType(
        documentId: UUID,
        summaryType: SummaryType
    ): DocumentSummary?

    fun findAllByDocument_Id(
        documentId: UUID
    ): List<DocumentSummary>

    fun findByDocument_IdAndSummaryTypeAndProcessingVersion(
        documentId: UUID,
        summaryType: SummaryType,
        processingVersion: Int
    ): DocumentSummary?

}
