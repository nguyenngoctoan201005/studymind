package com.studymind.backend.note.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.common.response.PageResponse
import com.studymind.backend.note.dto.CreateNoteFromMessageRequest
import com.studymind.backend.note.dto.CreateStudyNoteRequest
import com.studymind.backend.note.dto.StudyNoteResponse
import com.studymind.backend.note.dto.UpdateStudyNoteRequest
import com.studymind.backend.note.service.StudyNoteService
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.util.UUID

@RestController
@RequestMapping("/api/v1/notes")
@Tag(name = "Study Notes", description = "Markdown study notes linked to documents, pages, subjects, or RAG chat answers")
class StudyNoteController(
    private val studyNoteService: StudyNoteService
) {

    @GetMapping
    @Operation(summary = "List and search user's study notes with document, subject, colorTag, and text filters")
    fun listNotes(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "documentId", required = false) documentId: UUID?,
        @RequestParam(name = "subjectId", required = false) subjectId: UUID?,
        @RequestParam(name = "colorTag", required = false) colorTag: String?,
        @RequestParam(name = "q", required = false) query: String?,
        @RequestParam(name = "page", defaultValue = "0") page: Int,
        @RequestParam(name = "size", defaultValue = "20") size: Int
    ): ResponseEntity<ApiResponse<PageResponse<StudyNoteResponse>>> {
        val result = studyNoteService.listNotes(
            userId = principal.id,
            documentId = documentId,
            subjectId = subjectId,
            colorTagRaw = colorTag,
            query = query,
            page = page,
            size = size
        )
        return ResponseEntity.ok(
            ApiResponse.success(data = result, message = "Study notes retrieved successfully")
        )
    }

    @GetMapping("/{noteId}")
    @Operation(summary = "Get detail of an owned study note")
    fun getNoteDetail(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable noteId: UUID
    ): ResponseEntity<ApiResponse<StudyNoteResponse>> {
        val note = studyNoteService.getNoteDetail(principal.id, noteId)
        return ResponseEntity.ok(
            ApiResponse.success(data = note, message = "Study note retrieved successfully")
        )
    }

    @PostMapping
    @Operation(summary = "Create a new Markdown study note")
    fun createNote(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateStudyNoteRequest
    ): ResponseEntity<ApiResponse<StudyNoteResponse>> {
        val created = studyNoteService.createNote(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Study note created successfully"))
    }

    @PostMapping("/from-message")
    @Operation(summary = "Save an AI assistant RAG chat message directly as a study note")
    fun createNoteFromMessage(
        @AuthenticationPrincipal principal: SecurityUser,
        @Valid @RequestBody request: CreateNoteFromMessageRequest
    ): ResponseEntity<ApiResponse<StudyNoteResponse>> {
        val created = studyNoteService.createNoteFromMessage(principal.id, request)
        val location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/notes/{id}")
            .buildAndExpand(created.id)
            .toUri()
        return ResponseEntity
            .created(location)
            .body(ApiResponse.success(data = created, message = "Study note created from chat message"))
    }

    @PatchMapping("/{noteId}")
    @Operation(summary = "Update an owned study note")
    fun updateNote(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable noteId: UUID,
        @Valid @RequestBody request: UpdateStudyNoteRequest
    ): ResponseEntity<ApiResponse<StudyNoteResponse>> {
        val updated = studyNoteService.updateNote(principal.id, noteId, request)
        return ResponseEntity.ok(
            ApiResponse.success(data = updated, message = "Study note updated successfully")
        )
    }

    @DeleteMapping("/{noteId}")
    @Operation(summary = "Delete an owned study note")
    fun deleteNote(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable noteId: UUID
    ): ResponseEntity<Void> {
        studyNoteService.deleteNote(principal.id, noteId)
        return ResponseEntity.noContent().build()
    }
}
