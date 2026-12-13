package com.example.studymind_frontend.feature.note.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.feature.note.data.remote.*
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NoteRepositoryImpl @Inject constructor(
    private val noteApi: NoteApi,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : NoteRepository {

    override suspend fun listBookmarks(documentId: String): AppResult<List<DocumentBookmark>> =
        withContext(dispatchers.io) {
            safeApiCall(json) { noteApi.listBookmarks(documentId) }
                .map { list -> list.map { it.toDomain() } }
        }

    override suspend fun upsertBookmark(
        documentId: String,
        pageNumber: Int,
        label: String?
    ): AppResult<DocumentBookmark> = withContext(dispatchers.io) {
        safeApiCall(json) {
            noteApi.upsertBookmark(
                documentId = documentId,
                request = UpsertBookmarkRequestDto(
                    pageNumber = pageNumber,
                    label = label?.trim()?.ifEmpty { null }
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteBookmark(documentId: String, bookmarkId: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            safeEmptyApiCall(json) { noteApi.deleteBookmark(documentId, bookmarkId) }
        }

    override suspend fun deleteBookmarkByPage(documentId: String, pageNumber: Int): AppResult<Unit> =
        withContext(dispatchers.io) {
            safeEmptyApiCall(json) { noteApi.deleteBookmarkByPage(documentId, pageNumber) }
        }

    override suspend fun listNotes(
        documentId: String?,
        subjectId: String?,
        colorTag: NoteColorTag?,
        query: String?,
        page: Int,
        size: Int
    ): AppResult<List<StudyNote>> = withContext(dispatchers.io) {
        safeApiCall(json) {
            noteApi.listNotes(
                documentId = documentId,
                subjectId = subjectId,
                colorTag = colorTag?.apiValue,
                query = query?.trim()?.takeIf { it.isNotEmpty() },
                page = page,
                size = size
            )
        }.map { pageDto -> pageDto.content.map { it.toDomain() } }
    }

    override suspend fun getNoteDetail(noteId: String): AppResult<StudyNote> =
        withContext(dispatchers.io) {
            safeApiCall(json) { noteApi.getNoteDetail(noteId) }.map { it.toDomain() }
        }

    override suspend fun createNote(
        title: String,
        content: String,
        documentId: String?,
        subjectId: String?,
        pageNumber: Int?,
        colorTag: NoteColorTag,
        isPinned: Boolean
    ): AppResult<StudyNote> = withContext(dispatchers.io) {
        safeApiCall(json) {
            noteApi.createNote(
                CreateStudyNoteRequestDto(
                    subjectId = subjectId,
                    documentId = documentId,
                    pageNumber = pageNumber,
                    title = title.trim(),
                    content = content.trim(),
                    colorTag = colorTag.apiValue,
                    isPinned = isPinned
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun createNoteFromMessage(
        messageId: String,
        title: String?,
        colorTag: NoteColorTag
    ): AppResult<StudyNote> = withContext(dispatchers.io) {
        safeApiCall(json) {
            noteApi.createNoteFromMessage(
                CreateNoteFromMessageRequestDto(
                    messageId = messageId,
                    title = title?.trim()?.ifEmpty { null },
                    colorTag = colorTag.apiValue
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun updateNote(
        noteId: String,
        title: String?,
        content: String?,
        colorTag: NoteColorTag?,
        isPinned: Boolean?,
        pageNumber: Int?,
        subjectId: String?
    ): AppResult<StudyNote> = withContext(dispatchers.io) {
        safeApiCall(json) {
            noteApi.updateNote(
                noteId = noteId,
                request = UpdateStudyNoteRequestDto(
                    title = title?.trim(),
                    content = content?.trim(),
                    colorTag = colorTag?.apiValue,
                    isPinned = isPinned,
                    pageNumber = pageNumber,
                    subjectId = subjectId
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun deleteNote(noteId: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            safeEmptyApiCall(json) { noteApi.deleteNote(noteId) }
        }
}

internal fun BookmarkResponseDto.toDomain(): DocumentBookmark = DocumentBookmark(
    id = id,
    documentId = documentId,
    pageNumber = pageNumber,
    label = label,
    createdAt = createdAt
)

internal fun StudyNoteResponseDto.toDomain(): StudyNote = StudyNote(
    id = id,
    subjectId = subjectId,
    subjectName = subjectName,
    documentId = documentId,
    documentTitle = documentTitle,
    pageNumber = pageNumber,
    sourceMessageId = sourceMessageId,
    title = title,
    content = content,
    colorTag = NoteColorTag.fromRaw(colorTag),
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt
)
