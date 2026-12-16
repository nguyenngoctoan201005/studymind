package com.studymind.backend.document.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.document.dto.AssignDocumentSubjectRequest
import com.studymind.backend.document.dto.DocumentPagesResponse
import com.studymind.backend.document.dto.DocumentProcessingResponse
import com.studymind.backend.document.dto.DocumentResponse
import com.studymind.backend.document.dto.DocumentStatusResponse
import com.studymind.backend.document.dto.UpdateDocumentRequest
import com.studymind.backend.document.dto.UpdateReadingProgressRequest
import com.studymind.backend.document.service.DocumentFileDownload
import com.studymind.backend.document.service.DocumentProcessingService
import com.studymind.backend.document.service.DocumentService
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.core.io.InputStreamResource
import org.springframework.core.io.Resource
import org.springframework.http.CacheControl
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpRange
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

@RestController
@RequestMapping("/api/v1/documents")
@Tag(name = "Documents", description = "Document (PDF, PPTX, DOCX) upload, listing, metadata, pages, preview, download, processing, status, and deletion")
class DocumentController(
    private val documentService: DocumentService,
    private val documentProcessingService: DocumentProcessingService
) {
    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(summary = "Upload a single document (PDF, PPTX, or DOCX)")
    fun uploadDocument(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestPart("file") file: MultipartFile,
        @RequestParam(name = "title", required = false) title: String?
    ): ResponseEntity<ApiResponse<DocumentResponse>> {
        val created = documentService.uploadDocument(
            userId = principal.id,
            file = file,
            title = title
        )
        val location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id)
            .toUri()

        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Document uploaded successfully"))
    }

    @GetMapping
    @Operation(summary = "List authenticated user's documents with search, status/subject filters, pagination, and sorting")
    fun listDocuments(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int,
        @RequestParam(name = "keyword", required = false) keyword: String?,
        @RequestParam(name = "status", required = false) status: String?,
        @RequestParam(name = "subjectId", required = false) subjectId: UUID?,
        @RequestParam(name = "uncategorized", defaultValue = "false") uncategorized: Boolean,
        @RequestParam(name = "sort", defaultValue = "createdAt,desc") sort: String
    ): ResponseEntity<ApiResponse<PageResponse<DocumentResponse>>> {
        val result = documentService.listDocuments(
            userId = principal.id,
            page = page,
            size = size,
            keyword = keyword,
            statusRaw = status,
            subjectId = subjectId,
            uncategorized = uncategorized,
            sortRaw = sort
        )
        return ResponseEntity.ok(
            ApiResponse.success(data = result, message = "Documents retrieved successfully")
        )
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get metadata detail of an owned document")
    fun getDocumentDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<DocumentResponse>> {
        val detail = documentService.getDocumentDetail(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = detail, message = "Document retrieved successfully")
        )
    }

    @GetMapping("/{id}/pages")
    @Operation(summary = "Get extracted structured pages/slides for an owned document (PPTX, DOCX, etc.)")
    fun getDocumentPages(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<DocumentPagesResponse>> {
        val pages = documentService.getDocumentPages(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = pages, message = "Document pages retrieved successfully")
        )
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Partially update allowed metadata fields of an owned document")
    fun updateDocument(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateDocumentRequest
    ): ResponseEntity<ApiResponse<DocumentResponse>> {
        val updated = documentService.updateDocument(principal.id, id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Document updated successfully")
        )
    }

    @PatchMapping("/{id}/subject")
    @Operation(summary = "Assign, change, or clear the subject of an owned document")
    fun assignDocumentSubject(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @RequestBody request: AssignDocumentSubjectRequest
    ): ResponseEntity<ApiResponse<DocumentResponse>> {
        val updated = documentService.assignDocumentSubject(principal.id, id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Document subject updated successfully")
        )
    }

    @PatchMapping("/{id}/reading-progress")
    @Operation(summary = "Update the user's document reading progress (lastReadPage, maxReadPage, lastOpenedAt)")
    fun updateReadingProgress(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateReadingProgressRequest
    ): ResponseEntity<ApiResponse<DocumentResponse>> {
        val updated = documentService.updateReadingProgress(principal.id, id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Reading progress updated successfully")
        )
    }

    @GetMapping("/{id}/preview")
    @Operation(summary = "Stream an owned document (PDF, PPTX, DOCX) inline with its original content type (supports HTTP byte ranges)")
    fun previewDocument(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @RequestHeader(name = HttpHeaders.RANGE, required = false) rangeHeader: String?
    ): ResponseEntity<Resource> {
        val fileDownload = documentService.loadDocumentFile(principal.id, id)
        return buildFileResponse(
            fileDownload = fileDownload,
            dispositionType = "inline",
            rangeHeader = rangeHeader
        )
    }

    @GetMapping("/{id}/download")
    @Operation(summary = "Download an owned document (PDF, PPTX, DOCX) as an attachment with its original file name and content type")
    fun downloadDocument(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<Resource> {
        val fileDownload = documentService.loadDocumentFile(principal.id, id)
        return buildFileResponse(
            fileDownload = fileDownload,
            dispositionType = "attachment",
            rangeHeader = null
        )
    }

    @PostMapping("/{id}/process")
    @Operation(summary = "Request asynchronous processing and embedding for an UPLOADED document")
    fun processDocument(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<DocumentProcessingResponse>> {
        val accepted = documentProcessingService.requestProcess(principal.id, id)
        return ResponseEntity
            .status(HttpStatus.ACCEPTED)
            .body(ApiResponse.success(data = accepted, message = "Document processing accepted"))
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Retry asynchronous processing and embedding for a FAILED document")
    fun retryDocumentProcessing(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<DocumentProcessingResponse>> {
        val accepted = documentProcessingService.requestRetry(principal.id, id)
        return ResponseEntity
            .status(HttpStatus.ACCEPTED)
            .body(ApiResponse.success(data = accepted, message = "Document retry accepted"))
    }

    @GetMapping("/{id}/status")
    @Operation(summary = "Get the persisted processing status of an owned document")
    fun getDocumentStatus(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<DocumentStatusResponse>> {
        val status = documentService.getDocumentStatus(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = status, message = "Document status retrieved successfully")
        )
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned document, its stored file, and indexed vectors")
    fun deleteDocument(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<Void> {
        documentService.deleteDocument(principal.id, id)
        return ResponseEntity.noContent().build()
    }

    private fun buildFileResponse(
        fileDownload: DocumentFileDownload,
        dispositionType: String,
        rangeHeader: String?
    ): ResponseEntity<Resource> {
        val contentDisposition = ContentDisposition.builder(dispositionType)
            .filename(fileDownload.fileName, StandardCharsets.UTF_8)
            .build()

        val commonHeaders = HttpHeaders().apply {
            contentType = runCatching { MediaType.parseMediaType(fileDownload.contentType) }
                .getOrDefault(MediaType.APPLICATION_OCTET_STREAM)
            setContentDisposition(contentDisposition)
            set("X-Content-Type-Options", "nosniff")
            cacheControl = CacheControl.noStore().cachePrivate().headerValue
            set(HttpHeaders.ACCEPT_RANGES, "bytes")
        }

        if (!rangeHeader.isNullOrBlank()) {
            val ranges = try {
                HttpRange.parseRanges(rangeHeader)
            } catch (_: IllegalArgumentException) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */${fileDownload.contentLength}")
                    .build()
            }

            if (ranges.isEmpty() || fileDownload.contentLength <= 0L) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */${fileDownload.contentLength}")
                    .build()
            }

            val range = ranges.first()
            val start = range.getRangeStart(fileDownload.contentLength)
            val end = range.getRangeEnd(fileDownload.contentLength)
            if (start < 0 || start >= fileDownload.contentLength || end < start) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */${fileDownload.contentLength}")
                    .build()
            }

            val regionLength = (end - start) + 1
            val rawStream = fileDownload.resource.inputStream
            try {
                rawStream.skipNBytes(start)
            } catch (ex: Throwable) {
                rawStream.close()
                throw ex
            }
            val boundedResource = InputStreamResource(BoundedInputStream(rawStream, regionLength))
            commonHeaders.contentLength = regionLength
            commonHeaders.set(HttpHeaders.CONTENT_RANGE, "bytes $start-$end/${fileDownload.contentLength}")
            return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                .headers(commonHeaders)
                .body(boundedResource)
        }

        commonHeaders.contentLength = fileDownload.contentLength
        return ResponseEntity.ok()
            .headers(commonHeaders)
            .body(fileDownload.resource)
    }

    private class BoundedInputStream(
        input: InputStream,
        private var remaining: Long
    ) : FilterInputStream(input) {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = super.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = super.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }
    }
}
