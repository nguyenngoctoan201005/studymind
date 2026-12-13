package com.studymind.backend.document.repository

import com.studymind.backend.document.entity.DocumentExtractedPage
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface DocumentExtractedPageRepository : JpaRepository<DocumentExtractedPage, UUID> {
    fun findAllByDocument_IdAndProcessingVersionOrderByPageNumberAsc(
        documentId: UUID,
        processingVersion: Int
    ): List<DocumentExtractedPage>

    fun deleteAllByDocument_Id(documentId: UUID)
}
