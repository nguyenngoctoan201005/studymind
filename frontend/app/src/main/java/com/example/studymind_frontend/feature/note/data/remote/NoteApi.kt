package com.example.studymind_frontend.feature.note.data.remote

import com.example.studymind_frontend.core.network.ApiResponseDto
import com.example.studymind_frontend.core.network.PageResponseDto
import retrofit2.Response
import retrofit2.http.*

interface NoteApi {
    @GET("documents/{documentId}/bookmarks")
    suspend fun listBookmarks(
        @Path("documentId") documentId: String
    ): Response<ApiResponseDto<List<BookmarkResponseDto>>>

    @POST("documents/{documentId}/bookmarks")
    suspend fun upsertBookmark(
        @Path("documentId") documentId: String,
        @Body request: UpsertBookmarkRequestDto
    ): Response<ApiResponseDto<BookmarkResponseDto>>

    @DELETE("documents/{documentId}/bookmarks/{bookmarkId}")
    suspend fun deleteBookmark(
        @Path("documentId") documentId: String,
        @Path("bookmarkId") bookmarkId: String
    ): Response<Unit>

    @DELETE("documents/{documentId}/bookmarks/page/{pageNumber}")
    suspend fun deleteBookmarkByPage(
        @Path("documentId") documentId: String,
        @Path("pageNumber") pageNumber: Int
    ): Response<Unit>

    @GET("notes")
    suspend fun listNotes(
        @Query("documentId") documentId: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("colorTag") colorTag: String? = null,
        @Query("q") query: String? = null,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 50
    ): Response<ApiResponseDto<PageResponseDto<StudyNoteResponseDto>>>

    @GET("notes/{noteId}")
    suspend fun getNoteDetail(
        @Path("noteId") noteId: String
    ): Response<ApiResponseDto<StudyNoteResponseDto>>

    @POST("notes")
    suspend fun createNote(
        @Body request: CreateStudyNoteRequestDto
    ): Response<ApiResponseDto<StudyNoteResponseDto>>

    @POST("notes/from-message")
    suspend fun createNoteFromMessage(
        @Body request: CreateNoteFromMessageRequestDto
    ): Response<ApiResponseDto<StudyNoteResponseDto>>

    @PATCH("notes/{noteId}")
    suspend fun updateNote(
        @Path("noteId") noteId: String,
        @Body request: UpdateStudyNoteRequestDto
    ): Response<ApiResponseDto<StudyNoteResponseDto>>

    @DELETE("notes/{noteId}")
    suspend fun deleteNote(
        @Path("noteId") noteId: String
    ): Response<Unit>
}
