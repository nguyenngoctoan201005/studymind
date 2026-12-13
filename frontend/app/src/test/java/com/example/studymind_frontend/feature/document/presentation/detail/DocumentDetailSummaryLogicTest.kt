package com.example.studymind_frontend.feature.document.presentation.detail

import androidx.lifecycle.SavedStateHandle
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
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
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import com.example.studymind_frontend.ui.navigation.DocumentDetailTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentDetailSummaryLogicTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `switching summary segment only invokes GET and never POST`() = runTest {
        val summaryRepo = FakeSummaryRepository()
        val vm = createViewModel(summaryRepo)
        advanceUntilIdle()

        vm.onSelectTab(DocumentDetailTab.SUMMARY)
        advanceUntilIdle()
        vm.onSelectSummaryType(SummaryType.SHORT)
        advanceUntilIdle()

        assertEquals(0, summaryRepo.generateCalls)
        assertEquals(listOf(SummaryType.DETAILED, SummaryType.SHORT), summaryRepo.getCalls)
    }

    @Test
    fun `regenerate failure preserves existing summary content`() = runTest {
        val existing = sampleSummary(SummaryType.DETAILED, "Bản tóm tắt cũ vẫn phải được giữ")
        val summaryRepo = FakeSummaryRepository(
            stored = mutableMapOf(SummaryType.DETAILED to existing),
            nextGenerateResult = AppResult.Error(
                AppError.Api(503, ApiErrorCode.LLM_SERVICE_ERROR, "AI_503_LLM", "Unavailable")
            )
        )
        val vm = createViewModel(summaryRepo)
        advanceUntilIdle()

        vm.onSelectTab(DocumentDetailTab.SUMMARY)
        advanceUntilIdle()
        assertEquals(existing, vm.uiState.value.summaryTab.currentSummary)

        vm.onGenerateSummary(regenerate = true)
        advanceUntilIdle()

        assertEquals(existing, vm.uiState.value.summaryTab.currentSummary)
        assertNotNull(vm.uiState.value.summaryTab.generateError)
        assertFalse(vm.uiState.value.summaryTab.isGenerating)
    }

    @Test
    fun `timeout on generate reconciles via GET without auto-retrying POST`() = runTest {
        val serverSaved = sampleSummary(SummaryType.DETAILED, "Server đã lưu thành công lúc timeout")
        val summaryRepo = FakeSummaryRepository(
            stored = mutableMapOf(),
            nextGenerateResult = AppResult.Error(AppError.Timeout(isIndeterminateState = true)),
            onGenerateTimeoutPopulate = serverSaved
        )
        val vm = createViewModel(summaryRepo)
        advanceUntilIdle()

        vm.onSelectTab(DocumentDetailTab.SUMMARY)
        advanceUntilIdle()
        assertNull(vm.uiState.value.summaryTab.currentSummary)

        vm.onGenerateSummary(regenerate = false)
        advanceUntilIdle()

        assertEquals(1, summaryRepo.generateCalls)
        assertEquals(serverSaved, vm.uiState.value.summaryTab.currentSummary)
        assertNull(vm.uiState.value.summaryTab.generateError)
    }

    @Test
    fun `delete current summary vs all summaries updates cache cleanly`() = runTest {
        val s1 = sampleSummary(SummaryType.DETAILED, "Chi tiết")
        val s2 = sampleSummary(SummaryType.SHORT, "Ngắn gọn")
        val summaryRepo = FakeSummaryRepository(
            stored = mutableMapOf(SummaryType.DETAILED to s1, SummaryType.SHORT to s2)
        )
        val vm = createViewModel(summaryRepo)
        advanceUntilIdle()

        vm.onSelectTab(DocumentDetailTab.SUMMARY)
        advanceUntilIdle()
        vm.onConfirmDeleteSummary(DeleteSummaryScope.CURRENT_TYPE_ONLY)
        advanceUntilIdle()

        assertNull(vm.uiState.value.summaryTab.cachedSummaries[SummaryType.DETAILED])
        assertEquals(SummaryType.DETAILED, summaryRepo.lastDeleteType)

        vm.onSelectSummaryType(SummaryType.SHORT)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.summaryTab.currentSummary)

        vm.onConfirmDeleteSummary(DeleteSummaryScope.ALL_TYPES)
        advanceUntilIdle()

        assertNull(summaryRepo.lastDeleteType)
        assertTrue(vm.uiState.value.summaryTab.cachedSummaries.isEmpty())
    }

    private fun createViewModel(summaryRepo: FakeSummaryRepository): DocumentDetailViewModel {
        val handle = SavedStateHandle(
            mapOf(
                "documentId" to "doc-1",
                "initialTab" to DocumentDetailTab.PDF,
                "initialPage" to null
            )
        )
        return DocumentDetailViewModel(
            savedStateHandle = handle,
            documentRepository = FakeDocumentRepository(),
            summaryRepository = summaryRepo,
            subjectRepository = FakeSubjectRepository(),
            noteRepository = FakeNoOpNoteRepository()
        )
    }

    private fun sampleSummary(type: SummaryType, content: String) = DocumentSummary(
        id = "sum-${type.name}",
        documentId = "doc-1",
        summaryType = type,
        content = content,
        modelName = "openai/gpt-4o-mini",
        processingVersion = 1,
        stale = false,
        createdAt = "2026-12-01T10:00:00Z",
        updatedAt = "2026-12-01T10:01:00Z"
    )
}

private class FakeSummaryRepository(
    val stored: MutableMap<SummaryType, DocumentSummary> = mutableMapOf(),
    var nextGenerateResult: AppResult<DocumentSummary>? = null,
    val onGenerateTimeoutPopulate: DocumentSummary? = null
) : DocumentSummaryRepository {
    val getCalls = mutableListOf<SummaryType>()
    var generateCalls = 0
    var lastDeleteType: SummaryType? = SummaryType.KEY_POINTS

    override suspend fun getSummary(documentId: String, summaryType: SummaryType): AppResult<DocumentSummary> {
        getCalls.add(summaryType)
        val item = stored[summaryType]
        return if (item != null) {
            AppResult.Success(item)
        } else {
            AppResult.Error(
                AppError.Api(404, ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND, "DOC_404_SUMMARY", "Not found")
            )
        }
    }

    override suspend fun generateSummary(
        documentId: String,
        summaryType: SummaryType,
        regenerate: Boolean
    ): AppResult<DocumentSummary> {
        generateCalls++
        if (onGenerateTimeoutPopulate != null) {
            stored[summaryType] = onGenerateTimeoutPopulate
        }
        return nextGenerateResult ?: AppResult.Error(AppError.Unknown())
    }

    override suspend fun deleteSummary(documentId: String, summaryType: SummaryType?): AppResult<Unit> {
        lastDeleteType = summaryType
        if (summaryType == null) stored.clear() else stored.remove(summaryType)
        return AppResult.Success(Unit)
    }
}

private class FakeDocumentRepository : DocumentRepository {
    override fun observeDocumentsPaged(query: DocumentQuery): Flow<PagingData<DocumentItem>> = emptyFlow()
    override suspend fun getDocumentsForPicker(query: DocumentQuery): AppResult<List<DocumentItem>> =
        AppResult.Success(emptyList())
    override suspend fun uploadPdf(payload: PdfUploadPayload, onProgress: (Float) -> Unit): AppResult<DocumentUploadOutcome> =
        AppResult.Error(AppError.Unknown())
    override suspend fun getDocumentDetail(id: String): AppResult<DocumentItem> = AppResult.Success(
        DocumentItem(
            id = id,
            title = "Test Doc",
            fileName = "test.pdf",
            fileSize = 1024L,
            contentType = "application/pdf",
            totalPages = 3,
            totalChunks = 5,
            processingVersion = 1,
            status = DocumentStatus.READY,
            subjectId = null,
            processedAt = "2026-12-01T10:00:00Z",
            createdAt = "2026-12-01T10:00:00Z",
            updatedAt = "2026-12-01T10:00:00Z"
        )
    )
    override suspend fun renameDocument(id: String, newTitle: String): AppResult<DocumentItem> = getDocumentDetail(id)
    override suspend fun assignDocumentSubject(id: String, subjectId: String?): AppResult<DocumentItem> = getDocumentDetail(id)
    override suspend fun updateReadingProgress(id: String, lastReadPage: Int): AppResult<DocumentItem> = getDocumentDetail(id)
    override suspend fun getDocumentStatus(id: String): AppResult<DocumentStatusSnapshot> = AppResult.Error(AppError.Unknown())
    override suspend fun triggerProcess(id: String): AppResult<DocumentProcessingTicket> = AppResult.Error(AppError.Unknown())
    override suspend fun retryProcessing(id: String): AppResult<DocumentProcessingTicket> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDocument(id: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getOrFetchPreviewPdf(
        documentId: String,
        processingVersion: Int,
        forceRefresh: Boolean,
        onProgress: (Float) -> Unit
    ): AppResult<File> = AppResult.Error(AppError.Network())
    override suspend fun downloadPdfToDevice(documentId: String, fallbackFileName: String): AppResult<DownloadedPdfResult> =
        AppResult.Error(AppError.Network())
}

private class FakeSubjectRepository : SubjectRepository {
    override fun observeSubjectsPaged(keyword: String?, sort: SubjectSortOption): Flow<PagingData<Subject>> = emptyFlow()
    override suspend fun getAllSubjects(keyword: String?): AppResult<List<Subject>> = AppResult.Success(emptyList())
    override suspend fun getSubjectDetail(id: String): AppResult<Subject> = AppResult.Error(AppError.Unknown())
    override suspend fun createSubject(name: String, description: String?, examDate: String?, targetWeeklyMinutes: Int?): AppResult<Subject> = AppResult.Error(AppError.Unknown())
    override suspend fun updateSubject(id: String, name: String?, description: String?, examDate: String?, clearExamDate: Boolean, targetWeeklyMinutes: Int?): AppResult<Subject> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteSubject(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeNoOpNoteRepository : NoteRepository {
    override suspend fun listBookmarks(documentId: String): AppResult<List<DocumentBookmark>> = AppResult.Success(emptyList())
    override suspend fun upsertBookmark(documentId: String, pageNumber: Int, label: String?): AppResult<DocumentBookmark> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteBookmark(documentId: String, bookmarkId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deleteBookmarkByPage(documentId: String, pageNumber: Int): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun listNotes(documentId: String?, subjectId: String?, colorTag: NoteColorTag?, query: String?, page: Int, size: Int): AppResult<List<StudyNote>> = AppResult.Success(emptyList())
    override suspend fun getNoteDetail(noteId: String): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun createNote(title: String, content: String, documentId: String?, subjectId: String?, pageNumber: Int?, colorTag: NoteColorTag, isPinned: Boolean): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun createNoteFromMessage(messageId: String, title: String?, colorTag: NoteColorTag): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun updateNote(noteId: String, title: String?, content: String?, colorTag: NoteColorTag?, isPinned: Boolean?, pageNumber: Int?, subjectId: String?): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteNote(noteId: String): AppResult<Unit> = AppResult.Success(Unit)
}
