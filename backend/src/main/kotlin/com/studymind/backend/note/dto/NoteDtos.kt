package com.studymind.backend.note.dto

import com.studymind.backend.note.enums.NoteColorTag
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

data class UpsertBookmarkRequest(
    @field:Min(value = 1, message = "pageNumber must be at least 1")
    val pageNumber: Int,

    @field:Size(max = 120, message = "label must not exceed 120 characters")
    val label: String? = null
)

data class BookmarkResponse(
    val id: UUID,
    val documentId: UUID,
    val pageNumber: Int,
    val label: String?,
    val createdAt: Instant
)

data class CreateStudyNoteRequest(
    val subjectId: UUID? = null,
    val documentId: UUID? = null,

    @field:Min(value = 1, message = "pageNumber must be at least 1")
    val pageNumber: Int? = null,

    val messageId: UUID? = null,

    @field:NotBlank(message = "title must not be blank")
    @field:Size(max = 200, message = "title must not exceed 200 characters")
    val title: String,

    @field:NotBlank(message = "content must not be blank")
    @field:Size(max = 20000, message = "content must not exceed 20000 characters")
    val content: String,

    val colorTag: NoteColorTag = NoteColorTag.DEFAULT,
    val isPinned: Boolean = false
)

data class CreateNoteFromMessageRequest(
    val messageId: UUID,

    @field:Size(max = 200, message = "title must not exceed 200 characters")
    val title: String? = null,

    val colorTag: NoteColorTag = NoteColorTag.BLUE
)

data class UpdateStudyNoteRequest(
    @field:Size(max = 200, message = "title must not exceed 200 characters")
    val title: String? = null,

    @field:Size(max = 20000, message = "content must not exceed 20000 characters")
    val content: String? = null,

    val colorTag: NoteColorTag? = null,
    val isPinned: Boolean? = null,

    @field:Min(value = 1, message = "pageNumber must be at least 1")
    val pageNumber: Int? = null,

    val subjectId: UUID? = null
)

data class StudyNoteResponse(
    val id: UUID,
    val subjectId: UUID?,
    val subjectName: String?,
    val documentId: UUID?,
    val documentTitle: String?,
    val pageNumber: Int?,
    val sourceMessageId: UUID?,
    val title: String,
    val content: String,
    val colorTag: NoteColorTag,
    val isPinned: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant
)
