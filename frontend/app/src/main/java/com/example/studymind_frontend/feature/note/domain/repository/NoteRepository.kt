package com.example.studymind_frontend.feature.note.domain.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote

interface NoteRepository {
    // Bookmarks
    suspend fun listBookmarks(documentId: String): AppResult<List<DocumentBookmark>>
    suspend fun upsertBookmark(documentId: String, pageNumber: Int, label: String? = null): AppResult<DocumentBookmark>
    suspend fun deleteBookmark(documentId: String, bookmarkId: String): AppResult<Unit>
    suspend fun deleteBookmarkByPage(documentId: String, pageNumber: Int): AppResult<Unit>

    // Study Notes
    suspend fun listNotes(
        documentId: String? = null,
        subjectId: String? = null,
        colorTag: NoteColorTag? = null,
        query: String? = null,
        page: Int = 0,
        size: Int = 50
    ): AppResult<List<StudyNote>>

    suspend fun getNoteDetail(noteId: String): AppResult<StudyNote>

    suspend fun createNote(
        title: String,
        content: String,
        documentId: String? = null,
        subjectId: String? = null,
        pageNumber: Int? = null,
        colorTag: NoteColorTag = NoteColorTag.DEFAULT,
        isPinned: Boolean = false
    ): AppResult<StudyNote>

    suspend fun createNoteFromMessage(
        messageId: String,
        title: String? = null,
        colorTag: NoteColorTag = NoteColorTag.BLUE
    ): AppResult<StudyNote>

    suspend fun updateNote(
        noteId: String,
        title: String? = null,
        content: String? = null,
        colorTag: NoteColorTag? = null,
        isPinned: Boolean? = null,
        pageNumber: Int? = null,
        subjectId: String? = null
    ): AppResult<StudyNote>

    suspend fun deleteNote(noteId: String): AppResult<Unit>
}
