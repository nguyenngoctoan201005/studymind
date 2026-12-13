package com.example.studymind_frontend.feature.document.data.remote

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
data class DocumentResponseDto(
    val id: String,
    val title: String,
    val fileName: String,
    val fileSize: Long,
    val contentType: String,
    val totalPages: Int? = null,
    val totalChunks: Int = 0,
    val processingVersion: Int = 1,
    val status: String,
    val subjectId: String? = null,
    val processedAt: String? = null,
    val lastReadPage: Int? = null,
    val maxReadPage: Int = 0,
    val readingProgressPercent: Int = 0,
    val lastOpenedAt: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val sourceFormat: String = "PDF"
)

@Serializable
data class DocumentPageResponseDto(
    val pageNumber: Int,
    val pageTitle: String? = null,
    val content: String
)

@Serializable
data class DocumentPagesResponseDto(
    val documentId: String,
    val title: String,
    val sourceFormat: String = "PDF",
    val totalPages: Int = 0,
    val pages: List<DocumentPageResponseDto> = emptyList()
)

@Serializable
data class DocumentStatusResponseDto(
    val documentId: String,
    val status: String,
    val errorMessage: String? = null,
    val totalPages: Int? = null,
    val totalChunks: Int = 0,
    val processingVersion: Int = 1,
    val processedAt: String? = null,
    val updatedAt: String
)

@Serializable
data class DocumentProcessingResponseDto(
    val documentId: String,
    val status: String,
    val processingVersion: Int
)

@Serializable
data class UpdateDocumentRequestDto(
    val title: String
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class AssignDocumentSubjectRequestDto(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val subjectId: String? = null
)

@Serializable
data class UpdateReadingProgressRequestDto(
    val lastReadPage: Int
)
