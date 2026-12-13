package com.studymind.backend.note.controller

import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.note.dto.BookmarkResponse
import com.studymind.backend.note.dto.UpsertBookmarkRequest
import com.studymind.backend.note.service.BookmarkService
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
@RequestMapping("/api/v1/documents/{documentId}/bookmarks")
@Tag(name = "Bookmarks", description = "PDF page bookmarks per document")
class BookmarkController(
    private val bookmarkService: BookmarkService
) {

    @GetMapping
    @Operation(summary = "List all page bookmarks for an owned document")
    fun listBookmarks(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable documentId: UUID
    ): ResponseEntity<ApiResponse<List<BookmarkResponse>>> {
        val bookmarks = bookmarkService.listBookmarks(principal.id, documentId)
        return ResponseEntity.ok(
            ApiResponse.success(data = bookmarks, message = "Bookmarks retrieved successfully")
        )
    }

    @PostMapping
    @Operation(summary = "Create or update a page bookmark for an owned document")
    fun upsertBookmark(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable documentId: UUID,
        @Valid @RequestBody request: UpsertBookmarkRequest
    ): ResponseEntity<ApiResponse<BookmarkResponse>> {
        val outcome = bookmarkService.upsertBookmark(principal.id, documentId, request)
        return if (outcome.created) {
            val location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{bookmarkId}")
                .buildAndExpand(outcome.response.id)
                .toUri()
            ResponseEntity
                .created(location)
                .body(ApiResponse.success(data = outcome.response, message = "Bookmark created successfully"))
        } else {
            ResponseEntity.ok(
                ApiResponse.success(data = outcome.response, message = "Bookmark updated successfully")
            )
        }
    }

    @DeleteMapping("/{bookmarkId}")
    @Operation(summary = "Delete an owned document bookmark by ID")
    fun deleteBookmark(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable documentId: UUID,
        @PathVariable bookmarkId: UUID
    ): ResponseEntity<Void> {
        bookmarkService.deleteBookmark(principal.id, documentId, bookmarkId)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/page/{pageNumber}")
    @Operation(summary = "Delete an owned document bookmark by 1-based page number")
    fun deleteBookmarkByPage(
        @AuthenticationPrincipal principal: SecurityUser,
        @PathVariable documentId: UUID,
        @PathVariable pageNumber: Int
    ): ResponseEntity<Void> {
        bookmarkService.deleteBookmarkByPage(principal.id, documentId, pageNumber)
        return ResponseEntity.noContent().build()
    }
}
