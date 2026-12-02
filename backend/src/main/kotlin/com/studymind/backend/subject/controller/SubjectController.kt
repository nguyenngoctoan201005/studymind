package com.studymind.backend.subject.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.security.model.SecurityUser
import com.studymind.backend.subject.dto.CreateSubjectRequest
import com.studymind.backend.subject.dto.SubjectResponse
import com.studymind.backend.subject.dto.UpdateSubjectRequest
import com.studymind.backend.subject.service.SubjectService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.util.UUID

@RestController
@RequestMapping("/api/v1/subjects")
@Tag(name = "Subjects", description = "Subject CRUD and document categorization management")
class SubjectController(
    private val subjectService: SubjectService
) {
    @PostMapping
    @Operation(summary = "Create a new subject for the authenticated user")
    fun createSubject(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateSubjectRequest
    ): ResponseEntity<ApiResponse<SubjectResponse>> {
        val created = subjectService.createSubject(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id)
            .toUri()

        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Subject created successfully"))
    }

    @GetMapping
    @Operation(summary = "List authenticated user's subjects with search, pagination, sorting, and document counts")
    fun listSubjects(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int,
        @RequestParam(name = "keyword", required = false) keyword: String?,
        @RequestParam(name = "sort", defaultValue = "name,asc") sort: String
    ): ResponseEntity<ApiResponse<PageResponse<SubjectResponse>>> {
        val result = subjectService.listSubjects(
            userId = principal.id,
            page = page,
            size = size,
            keyword = keyword,
            sortRaw = sort
        )
        return ResponseEntity.ok(
            ApiResponse.success(data = result, message = "Subjects retrieved successfully")
        )
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get metadata and document count of an owned subject")
    fun getSubjectDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<ApiResponse<SubjectResponse>> {
        val detail = subjectService.getSubjectDetail(principal.id, id)
        return ResponseEntity.ok(
            ApiResponse.success(data = detail, message = "Subject retrieved successfully")
        )
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Partially update an owned subject's name or description")
    fun updateSubject(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateSubjectRequest
    ): ResponseEntity<ApiResponse<SubjectResponse>> {
        val updated = subjectService.updateSubject(principal.id, id, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Subject updated successfully")
        )
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned subject and uncategorize its documents without deleting documents or vectors")
    fun deleteSubject(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable id: UUID
    ): ResponseEntity<Void> {
        subjectService.deleteSubject(principal.id, id)
        return ResponseEntity.noContent().build()
    }
}
