package com.studymind.backend.note.repository

import com.studymind.backend.note.entity.DocumentBookmark
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface DocumentBookmarkRepository : JpaRepository<DocumentBookmark, UUID> {
    fun findAllByUser_IdAndDocument_IdOrderByPageNumberAsc(
        userId: UUID,
        documentId: UUID
    ): List<DocumentBookmark>

    fun findByUser_IdAndDocument_IdAndPageNumber(
        userId: UUID,
        documentId: UUID,
        pageNumber: Int
    ): DocumentBookmark?

    fun findByIdAndUser_IdAndDocument_Id(
        id: UUID,
        userId: UUID,
        documentId: UUID
    ): DocumentBookmark?
}
