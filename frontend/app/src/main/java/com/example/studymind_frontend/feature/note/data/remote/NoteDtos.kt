package com.example.studymind_frontend.feature.note.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class UpsertBookmarkRequestDto(
    val pageNumber: Int,
    val label: String? = null
)

@Serializable
data class BookmarkResponseDto(
    val id: String,
    val documentId: String,
    val pageNumber: Int,
    val label: String? = null,
    val createdAt: String
)

@Serializable
data class CreateStudyNoteRequestDto(
    val subjectId: String? = null,
    val documentId: String? = null,
    val pageNumber: Int? = null,
    val messageId: String? = null,
    val title: String,
    val content: String,
    val colorTag: String = "DEFAULT",
    val isPinned: Boolean = false
)

@Serializable
data class CreateNoteFromMessageRequestDto(
    val messageId: String,
    val title: String? = null,
    val colorTag: String = "BLUE"
)

@Serializable
data class UpdateStudyNoteRequestDto(
    val title: String? = null,
    val content: String? = null,
    val colorTag: String? = null,
    val isPinned: Boolean? = null,
    val pageNumber: Int? = null,
    val subjectId: String? = null
)

@Serializable
data class StudyNoteResponseDto(
    val id: String,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val documentId: String? = null,
    val documentTitle: String? = null,
    val pageNumber: Int? = null,
    val sourceMessageId: String? = null,
    val title: String,
    val content: String,
    val colorTag: String = "DEFAULT",
    val isPinned: Boolean = false,
    val createdAt: String,
    val updatedAt: String
)
