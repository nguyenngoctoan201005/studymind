package com.example.studymind_frontend.feature.note

import androidx.lifecycle.SavedStateHandle
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.feature.document.data.paging.toDomain
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.remote.UpdateReadingProgressRequestDto
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentProcessingTicket
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatusSnapshot
import com.example.studymind_frontend.feature.document.domain.model.DocumentSummary
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.document.domain.repository.DocumentSummaryRepository
import com.example.studymind_frontend.feature.document.presentation.detail.DocumentDetailViewModel
import com.example.studymind_frontend.feature.note.data.remote.NoteApi
import com.example.studymind_frontend.feature.note.data.repository.NoteRepositoryImpl
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.note.presentation.NotesViewModel
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import com.example.studymind_frontend.ui.navigation.DocumentDetailTab
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class NoteAndReadingUnitTest {

    private lateinit var server: MockWebServer
    private lateinit var noteRepository: NoteRepositoryImpl
    private lateinit var documentApi: DocumentApi

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = true
    }

    private val testDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        noteRepository = NoteRepositoryImpl(
            noteApi = retrofit.create(NoteApi::class.java),
            dispatchers = testDispatchers,
            json = json
        )
        documentApi = retrofit.create(DocumentApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `note repository full HTTP contract covering bookmarks, notes CRUD, from-message, search, and error mapping`() = runBlocking {
        var listPath = ""
        var progressBody = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    request.method == "PATCH" && path == "/api/v1/documents/doc-1/reading-progress" -> {
                        progressBody = request.body.readUtf8()
                        MockResponse().setResponseCode(200).setBody(SAMPLE_DOC_PROGRESS)
                    }
                    request.method == "GET" && path == "/api/v1/documents/doc-1/bookmarks" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_BOOKMARKS_LIST)
                    request.method == "POST" && path == "/api/v1/documents/doc-1/bookmarks" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_BOOKMARK)
                    request.method == "DELETE" && path == "/api/v1/documents/doc-1/bookmarks/page/7" ->
                        MockResponse().setResponseCode(204)
                    request.method == "POST" && path == "/api/v1/notes" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_NOTE)
                    request.method == "POST" && path == "/api/v1/notes/from-message" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_NOTE)
                    request.method == "GET" && path.startsWith("/api/v1/notes?") -> {
                        listPath = path
                        MockResponse().setResponseCode(200).setBody(SAMPLE_NOTES_PAGE)
                    }
                    request.method == "PATCH" && path == "/api/v1/notes/note-1" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_NOTE_PINNED)
                    request.method == "GET" && path == "/api/v1/notes/missing" ->
                        MockResponse().setResponseCode(404).setBody(SAMPLE_NOTE_NOT_FOUND)
                    request.method == "DELETE" && path == "/api/v1/notes/note-1" ->
                        MockResponse().setResponseCode(204)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Reading progress DTO + mapping
        val progressRes = documentApi.updateReadingProgress("doc-1", UpdateReadingProgressRequestDto(lastReadPage = 12))
        assertTrue(progressRes.isSuccessful)
        assertTrue(progressBody.contains("\"lastReadPage\":12"))
        val docDomain = progressRes.body()!!.data!!.toDomain()
        assertEquals(12, docDomain.lastReadPage)
        assertEquals(60, docDomain.readingProgressPercent)

        // Bookmarks
        val bookmarks = (noteRepository.listBookmarks("doc-1") as AppResult.Success).data
        assertEquals(1, bookmarks.size)
        assertEquals(7, bookmarks.first().pageNumber)

        val upserted = (noteRepository.upsertBookmark("doc-1", 7, "Banker") as AppResult.Success).data
        assertEquals("Banker", upserted.label)
        assertTrue(noteRepository.deleteBookmarkByPage("doc-1", 7) is AppResult.Success)

        // Study Notes
        val created = (noteRepository.createNote(
            title = "Ghi chú Deadlock",
            content = "4 điều kiện Coffman",
            documentId = "doc-1",
            pageNumber = 2,
            colorTag = NoteColorTag.AMBER
        ) as AppResult.Success).data
        assertEquals(NoteColorTag.AMBER, created.colorTag)

        val fromMsg = (noteRepository.createNoteFromMessage("msg-1") as AppResult.Success).data
        assertEquals("note-1", fromMsg.id)

        val notes = (noteRepository.listNotes(subjectId = "sub-1", colorTag = NoteColorTag.AMBER, query = "Deadlock") as AppResult.Success).data
        assertEquals(1, notes.size)
        assertTrue("Expected q=Deadlock in path: $listPath", listPath.contains("q=Deadlock"))
        assertTrue("Expected colorTag=AMBER in path: $listPath", listPath.contains("colorTag=AMBER"))

        val updated = (noteRepository.updateNote("note-1", isPinned = true) as AppResult.Success).data
        assertTrue(updated.isPinned)

        val notFoundErr = noteRepository.getNoteDetail("missing") as AppResult.Error
        assertEquals(ApiErrorCode.NOTE_NOT_FOUND, (notFoundErr.error as AppError.Api).errorCode)

        assertTrue(noteRepository.deleteNote("note-1") is AppResult.Success)
    }

    @Test
    fun `summary types enum includes GLOSSARY and STUDY_GUIDE with Vietnamese labels`() {
        assertEquals(5, SummaryType.entries.size)
        assertEquals(SummaryType.GLOSSARY, SummaryType.fromRaw("glossary"))
        assertEquals(SummaryType.STUDY_GUIDE, SummaryType.fromRaw("STUDY_GUIDE"))
        assertTrue(SummaryType.GLOSSARY.label.isNotBlank())
        assertTrue(SummaryType.STUDY_GUIDE.label.isNotBlank())
    }

    @Test
    fun `NotesViewModel creates, filters, pins, and deletes notes cleanly`() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        try {
            val fakeRepo = InMemoryNoteRepository()
            val vm = NotesViewModel(
                noteRepository = fakeRepo,
                subjectRepository = StubSubjectRepository()
            )
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.notes.size)

            vm.onOpenCreateSheet()
            vm.onSaveNote(
                title = "Ghi chú mới",
                content = "Nội dung ôn thi",
                pageNumber = null,
                colorTag = NoteColorTag.GREEN,
                isPinned = true
            )
            advanceUntilIdle()
            assertEquals(2, vm.uiState.value.notes.size)

            vm.onSelectColorFilter(NoteColorTag.GREEN)
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.notes.size)
            assertEquals(NoteColorTag.GREEN, vm.uiState.value.notes.first().colorTag)

            vm.onDeleteNote(vm.uiState.value.notes.first())
            advanceUntilIdle()
            assertEquals(0, vm.uiState.value.notes.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `DocumentDetailViewModel handles auto-resume, reading progress sync, inline bookmark dialog CRUD, jump-to-page, and save summary as note`() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        try {
            val fakeDocRepo = TrackingDocumentRepository(initialLastReadPage = 8)
            val fakeNoteRepo = InMemoryNoteRepository()
            val vm = DocumentDetailViewModel(
                savedStateHandle = SavedStateHandle(
                    mapOf("documentId" to "doc-1", "initialTab" to DocumentDetailTab.PDF, "initialPage" to null)
                ),
                documentRepository = fakeDocRepo,
                summaryRepository = StubSummaryRepository(),
                subjectRepository = StubSubjectRepository(),
                noteRepository = fakeNoteRepo
            )
            advanceUntilIdle()

            // 1. Auto-resume opened at lastReadPage = 8
            assertEquals(8, vm.uiState.value.initialPage)

            // 2. Settling on page 12 syncs once; repeating page 12 is deduplicated
            vm.onPdfPageSettled(12)
            vm.onPdfPageSettled(12)
            advanceUntilIdle()
            assertEquals(listOf(12), fakeDocRepo.syncedPages)
            assertEquals(12, vm.uiState.value.document?.lastReadPage)

            // 3. Inline Bookmark Dialog UX: create on page 5 with label directly from PDF
            vm.onToggleBookmarkOnPage(5)
            assertEquals(5, vm.uiState.value.bookmarkDialogPage)
            assertFalse(vm.uiState.value.bookmarkDialogIsExisting)
            vm.onConfirmBookmarkLabel("Định lý quan trọng")
            advanceUntilIdle()
            assertNull(vm.uiState.value.bookmarkDialogPage)
            assertEquals(1, vm.uiState.value.notesTab.bookmarks.size)
            assertEquals("Định lý quan trọng", vm.uiState.value.notesTab.bookmarks.first().label)

            // 4. Tapping bookmark icon again on page 5 opens dialog in existing mode & supports removal
            vm.onToggleBookmarkOnPage(5)
            assertTrue(vm.uiState.value.bookmarkDialogIsExisting)
            assertEquals("Định lý quan trọng", vm.uiState.value.bookmarkDialogInitialLabel)
            vm.onRemoveBookmarkFromDialog()
            advanceUntilIdle()
            assertNull(vm.uiState.value.bookmarkDialogPage)
            assertTrue(vm.uiState.value.notesTab.bookmarks.isEmpty())

            // 5. Jump to PDF page from Notes tab switches back to PDF and bumps trigger
            vm.onSelectTab(DocumentDetailTab.NOTES)
            val prevTrigger = vm.uiState.value.pdfJumpTrigger
            vm.onJumpToPdfPage(14)
            assertEquals(DocumentDetailTab.PDF, vm.uiState.value.selectedTab)
            assertEquals(14, vm.uiState.value.initialPage)
            assertEquals(prevTrigger + 1, vm.uiState.value.pdfJumpTrigger)

            // 6. Save GLOSSARY summary as PURPLE study note
            val glossary = DocumentSummary(
                id = "sum-1",
                documentId = "doc-1",
                summaryType = SummaryType.GLOSSARY,
                content = "## Thuật ngữ\n- **Deadlock:** Tắc nghẽn",
                modelName = "mock-llm",
                processingVersion = 1,
                stale = false,
                createdAt = "",
                updatedAt = ""
            )
            vm.onSaveSummaryAsNote(glossary)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.notesTab.notes.any { it.colorTag == NoteColorTag.PURPLE && it.title.startsWith("Thuật ngữ:") })
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class InMemoryNoteRepository : NoteRepository {
        private val bookmarks = mutableListOf<DocumentBookmark>()
        private val notes = mutableListOf(
            StudyNote(
                id = "n-1",
                subjectId = "sub-1",
                subjectName = "Hệ điều hành",
                documentId = "doc-1",
                documentTitle = "Giáo trình OS",
                pageNumber = 2,
                sourceMessageId = null,
                title = "Deadlock",
                content = "4 điều kiện Coffman",
                colorTag = NoteColorTag.BLUE,
                isPinned = false,
                createdAt = "2026-12-13T08:00:00Z",
                updatedAt = "2026-12-13T08:00:00Z"
            )
        )
        override suspend fun listBookmarks(documentId: String): AppResult<List<DocumentBookmark>> =
            AppResult.Success(bookmarks.filter { it.documentId == documentId }.sortedBy { it.pageNumber })
        override suspend fun upsertBookmark(documentId: String, pageNumber: Int, label: String?): AppResult<DocumentBookmark> {
            bookmarks.removeAll { it.documentId == documentId && it.pageNumber == pageNumber }
            val bm = DocumentBookmark("bm-$pageNumber", documentId, pageNumber, label, "2026-12-13T08:00:00Z")
            bookmarks.add(bm)
            return AppResult.Success(bm)
        }
        override suspend fun deleteBookmark(documentId: String, bookmarkId: String): AppResult<Unit> {
            bookmarks.removeAll { it.id == bookmarkId }
            return AppResult.Success(Unit)
        }
        override suspend fun deleteBookmarkByPage(documentId: String, pageNumber: Int): AppResult<Unit> {
            bookmarks.removeAll { it.documentId == documentId && it.pageNumber == pageNumber }
            return AppResult.Success(Unit)
        }
        override suspend fun listNotes(documentId: String?, subjectId: String?, colorTag: NoteColorTag?, query: String?, page: Int, size: Int): AppResult<List<StudyNote>> {
            val filtered = notes.filter {
                (documentId == null || it.documentId == documentId) &&
                    (subjectId == null || it.subjectId == subjectId) &&
                    (colorTag == null || it.colorTag == colorTag) &&
                    (query.isNullOrBlank() || it.title.contains(query, true) || it.content.contains(query, true))
            }
            return AppResult.Success(filtered)
        }
        override suspend fun getNoteDetail(noteId: String): AppResult<StudyNote> =
            notes.firstOrNull { it.id == noteId }?.let { AppResult.Success(it) } ?: AppResult.Error(AppError.Unknown())
        override suspend fun createNote(title: String, content: String, documentId: String?, subjectId: String?, pageNumber: Int?, colorTag: NoteColorTag, isPinned: Boolean): AppResult<StudyNote> {
            val item = StudyNote("n-${notes.size + 1}", subjectId, null, documentId, null, pageNumber, null, title, content, colorTag, isPinned, "", "")
            notes.add(0, item)
            return AppResult.Success(item)
        }
        override suspend fun createNoteFromMessage(messageId: String, title: String?, colorTag: NoteColorTag): AppResult<StudyNote> =
            createNote(title ?: "Từ Chat", "Nội dung", null, null, null, colorTag, false)
        override suspend fun updateNote(noteId: String, title: String?, content: String?, colorTag: NoteColorTag?, isPinned: Boolean?, pageNumber: Int?, subjectId: String?): AppResult<StudyNote> {
            val idx = notes.indexOfFirst { it.id == noteId }
            if (idx < 0) return AppResult.Error(AppError.Unknown())
            val old = notes[idx]
            val updated = old.copy(
                title = title ?: old.title,
                content = content ?: old.content,
                colorTag = colorTag ?: old.colorTag,
                isPinned = isPinned ?: old.isPinned,
                pageNumber = pageNumber ?: old.pageNumber
            )
            notes[idx] = updated
            return AppResult.Success(updated)
        }
        override suspend fun deleteNote(noteId: String): AppResult<Unit> {
            notes.removeAll { it.id == noteId }
            return AppResult.Success(Unit)
        }
    }

    private class StubSubjectRepository : SubjectRepository {
        override fun observeSubjectsPaged(keyword: String?, sort: SubjectSortOption): Flow<PagingData<Subject>> = emptyFlow()
        override suspend fun getAllSubjects(keyword: String?): AppResult<List<Subject>> = AppResult.Success(emptyList())
        override suspend fun getSubjectDetail(id: String): AppResult<Subject> = AppResult.Error(AppError.Unknown())
        override suspend fun createSubject(name: String, description: String?, examDate: String?, targetWeeklyMinutes: Int?): AppResult<Subject> = AppResult.Error(AppError.Unknown())
        override suspend fun updateSubject(id: String, name: String?, description: String?, examDate: String?, clearExamDate: Boolean, targetWeeklyMinutes: Int?): AppResult<Subject> = AppResult.Error(AppError.Unknown())
        override suspend fun deleteSubject(id: String): AppResult<Unit> = AppResult.Success(Unit)
    }

    private class TrackingDocumentRepository(initialLastReadPage: Int) : DocumentRepository {
        val syncedPages = mutableListOf<Int>()
        private var currentDoc = DocumentItem(
            id = "doc-1",
            title = "Giáo trình Hệ điều hành",
            fileName = "os.pdf",
            fileSize = 4096L,
            contentType = "application/pdf",
            totalPages = 20,
            totalChunks = 15,
            processingVersion = 1,
            status = DocumentStatus.READY,
            subjectId = "sub-1",
            processedAt = "2026-12-13T08:00:00Z",
            createdAt = "2026-12-13T08:00:00Z",
            updatedAt = "2026-12-13T08:00:00Z",
            lastReadPage = initialLastReadPage,
            maxReadPage = initialLastReadPage,
            readingProgressPercent = (initialLastReadPage * 100) / 20
        )

        override fun observeDocumentsPaged(query: DocumentQuery): Flow<PagingData<DocumentItem>> = emptyFlow()
        override suspend fun getDocumentsForPicker(query: DocumentQuery): AppResult<List<DocumentItem>> = AppResult.Success(emptyList())
        override suspend fun uploadPdf(payload: PdfUploadPayload, onProgress: (Float) -> Unit): AppResult<DocumentUploadOutcome> = AppResult.Error(AppError.Unknown())
        override suspend fun getDocumentDetail(id: String): AppResult<DocumentItem> = AppResult.Success(currentDoc)
        override suspend fun renameDocument(id: String, newTitle: String): AppResult<DocumentItem> = AppResult.Success(currentDoc)
        override suspend fun assignDocumentSubject(id: String, subjectId: String?): AppResult<DocumentItem> = AppResult.Success(currentDoc)
        override suspend fun updateReadingProgress(id: String, lastReadPage: Int): AppResult<DocumentItem> {
            syncedPages.add(lastReadPage)
            val newMax = maxOf(currentDoc.maxReadPage, lastReadPage)
            currentDoc = currentDoc.copy(
                lastReadPage = lastReadPage,
                maxReadPage = newMax,
                readingProgressPercent = (newMax * 100) / 20
            )
            return AppResult.Success(currentDoc)
        }
        override suspend fun getDocumentStatus(id: String): AppResult<DocumentStatusSnapshot> = AppResult.Error(AppError.Unknown())
        override suspend fun triggerProcess(id: String): AppResult<DocumentProcessingTicket> = AppResult.Error(AppError.Unknown())
        override suspend fun retryProcessing(id: String): AppResult<DocumentProcessingTicket> = AppResult.Error(AppError.Unknown())
        override suspend fun deleteDocument(id: String): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun getOrFetchPreviewPdf(documentId: String, processingVersion: Int, forceRefresh: Boolean, onProgress: (Float) -> Unit): AppResult<File> = AppResult.Error(AppError.Network())
        override suspend fun downloadPdfToDevice(documentId: String, fallbackFileName: String): AppResult<DownloadedPdfResult> = AppResult.Error(AppError.Network())
    }

    private class StubSummaryRepository : DocumentSummaryRepository {
        override suspend fun getSummary(documentId: String, summaryType: SummaryType): AppResult<DocumentSummary> = AppResult.Error(AppError.Unknown())
        override suspend fun generateSummary(documentId: String, summaryType: SummaryType, regenerate: Boolean): AppResult<DocumentSummary> = AppResult.Error(AppError.Unknown())
        override suspend fun deleteSummary(documentId: String, summaryType: SummaryType?): AppResult<Unit> = AppResult.Success(Unit)
    }

    companion object {
        private val SAMPLE_DOC_PROGRESS = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "id": "doc-1",
                "title": "Hệ điều hành",
                "fileName": "os.pdf",
                "fileSize": 10240,
                "contentType": "application/pdf",
                "totalPages": 20,
                "totalChunks": 25,
                "processingVersion": 1,
                "status": "READY",
                "lastReadPage": 12,
                "maxReadPage": 12,
                "readingProgressPercent": 60,
                "lastOpenedAt": "2026-12-13T08:00:00Z",
                "createdAt": "2026-12-13T07:00:00Z",
                "updatedAt": "2026-12-13T08:00:00Z"
              }
            }
        """.trimIndent()

        private val SAMPLE_BOOKMARK_OBJ = """
            {"id":"bm-1","documentId":"doc-1","pageNumber":7,"label":"Banker","createdAt":"2026-12-13T08:00:00Z"}
        """.trimIndent()

        private val SAMPLE_BOOKMARK = """{"success":true,"message":"OK","data":$SAMPLE_BOOKMARK_OBJ}"""
        private val SAMPLE_BOOKMARKS_LIST = """{"success":true,"message":"OK","data":[$SAMPLE_BOOKMARK_OBJ]}"""

        private val SAMPLE_NOTE_OBJ = """
            {
              "id": "note-1",
              "subjectId": "sub-1",
              "subjectName": "Hệ điều hành",
              "documentId": "doc-1",
              "documentTitle": "Giáo trình OS",
              "pageNumber": 2,
              "title": "Ghi chú Deadlock",
              "content": "4 điều kiện Coffman",
              "colorTag": "AMBER",
              "isPinned": false,
              "createdAt": "2026-12-13T08:00:00Z",
              "updatedAt": "2026-12-13T08:00:00Z"
            }
        """.trimIndent()

        private val SAMPLE_NOTE = """{"success":true,"message":"OK","data":$SAMPLE_NOTE_OBJ}"""
        private val SAMPLE_NOTE_PINNED = SAMPLE_NOTE.replace("\"isPinned\": false", "\"isPinned\": true")
        private val SAMPLE_NOTES_PAGE = """
            {
              "success": true,
              "message": "OK",
              "data": {
                "content": [$SAMPLE_NOTE_OBJ],
                "page": 0,
                "size": 50,
                "totalElements": 1,
                "totalPages": 1,
                "first": true,
                "last": true
              }
            }
        """.trimIndent()

        private val SAMPLE_NOTE_NOT_FOUND = """
            {
              "success": false,
              "code": "NOTE_404",
              "message": "Study note not found",
              "status": 404
            }
        """.trimIndent()
    }
}
