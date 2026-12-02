package com.studymind.backend.document.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.document.dto.CreateDocumentSummaryRequest
import com.studymind.backend.document.dto.DocumentSummaryResponse
import com.studymind.backend.document.enums.SummaryType
import com.studymind.backend.document.service.DocumentSummaryService
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/documents/{id}/summary")
@Tag(name = "Document Summaries", description = "AI document summarization, retrieval, regeneration, and deletion")
class DocumentSummaryController(
    private val documentSummaryService: DocumentSummaryService
) {
    @PostMapping
    @Operation(summary = "Generate, retrieve cached, or regenerate an AI summary for an owned READY document")
    fun createOrRegenerateSummary(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @RequestParam(name = "summaryType", required = false) summaryTypeParam: String?,
        @RequestParam(name = "regenerate", required = false) regenerateParam: Boolean?,
        @RequestBody(required = false) body: CreateDocumentSummaryRequest?
    ): ResponseEntity<ApiResponse<DocumentSummaryResponse>> {
        val resolvedType = when {
            !summaryTypeParam.isNullOrBlank() -> documentSummaryService.parseSummaryType(summaryTypeParam)
            body?.summaryType != null -> body.summaryType
            else -> SummaryType.DETAILED
        }
        val resolvedRegenerate = regenerateParam ?: body?.regenerate ?: false

        val outcome = documentSummaryService.createOrGetSummary(
            userId = principal.id,
            documentId = id,
            summaryType = resolvedType,
            regenerate = resolvedRegenerate
        )

        val status = if (outcome.createdNew) HttpStatus.CREATED else HttpStatus.OK
        val message = when {
            outcome.fromCache -> "Cached document summary retrieved successfully"
            outcome.createdNew -> "Document summary generated successfully"
            else -> "Document summary regenerated successfully"
        }

        return ResponseEntity
            .status(status)
            .body(ApiResponse.success(data = outcome.response, message = message))
    }

    @GetMapping
    @Operation(summary = "Get the saved AI summary for an owned document without invoking the LLM")
    fun getSummary(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @RequestParam(name = "summaryType", required = false) summaryTypeParam: String?
    ): ResponseEntity<ApiResponse<DocumentSummaryResponse>> {
        val resolvedType = documentSummaryService.parseSummaryType(summaryTypeParam, SummaryType.DETAILED)
        val summary = documentSummaryService.getSummary(principal.id, id, resolvedType)
        return ResponseEntity.ok(
            ApiResponse.success(data = summary, message = "Document summary retrieved successfully")
        )
    }

    @DeleteMapping
    @Operation(summary = "Delete the saved AI summary for an owned document without deleting the document or vectors")
    fun deleteSummary(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @RequestParam(name = "summaryType", required = false) summaryTypeParam: String?
    ): ResponseEntity<Void> {
        val resolvedType = if (summaryTypeParam.isNullOrBlank()) {
            null
        } else {
            documentSummaryService.parseSummaryType(summaryTypeParam)
        }
        documentSummaryService.deleteSummary(principal.id, id, resolvedType)
        return ResponseEntity.noContent().build()
    }
}
