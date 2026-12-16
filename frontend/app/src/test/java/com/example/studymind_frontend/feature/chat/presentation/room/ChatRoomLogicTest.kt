package com.example.studymind_frontend.feature.chat.presentation.room

import androidx.lifecycle.SavedStateHandle
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessage
import com.example.studymind_frontend.feature.chat.domain.model.ChatMessagePage
import com.example.studymind_frontend.feature.chat.domain.model.Conversation
import com.example.studymind_frontend.feature.chat.domain.model.ConversationDocument
import com.example.studymind_frontend.feature.chat.domain.model.ConversationSortOption
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
import com.example.studymind_frontend.feature.chat.domain.model.MessageSource
import com.example.studymind_frontend.feature.chat.domain.model.StudyMode
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import com.example.studymind_frontend.feature.chat.domain.validation.ChatValidation
import com.example.studymind_frontend.feature.flashcard.domain.model.CreatedMessageFlashcards
import com.example.studymind_frontend.feature.flashcard.domain.model.DueFlashcardsQueue
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckDetail
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckSummary
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardItem
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardReviewRating
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.document.domain.model.DocumentItem
import com.example.studymind_frontend.feature.document.domain.model.DocumentProcessingTicket
import com.example.studymind_frontend.feature.document.domain.model.DocumentQuery
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatusSnapshot
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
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
class ChatRoomLogicTest {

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
    fun `chat validation enforces 1 to 10 documents and 1 to 2000 characters question`() {
        assertNotNull(ChatValidation.validateSelectedDocumentIds(emptyList()))
        assertNull(ChatValidation.validateSelectedDocumentIds((1..10).map { "d$it" }))
        assertNotNull(ChatValidation.validateSelectedDocumentIds((1..11).map { "d$it" }))

        assertNotNull(ChatValidation.validateQuestion("   "))
        assertNull(ChatValidation.validateQuestion("a".repeat(2000)))
        assertNotNull(ChatValidation.validateQuestion("a".repeat(2001)))
    }

    @Test
    fun `canCreateFlashcard is false for no-context refusal answers and true for grounded answers`() {
        val sampleSource = MessageSource(
            id = "s-1",
            documentId = "d-1",
            documentName = "Giáo trình",
            qdrantPointId = "q-1",
            pageNumber = 2,
            excerpt = "Nội dung trích dẫn",
            relevanceScore = 0.85,
            processingVersion = 1,
            sourceOrder = 1
        )
        val refusalNoSources = ChatMessage(
            id = "m-refusal-1",
            conversationId = "c-1",
            role = MessageRole.ASSISTANT,
            content = "Tài liệu hiện tại không cung cấp đủ thông tin để trả lời câu hỏi này.",
            messageOrder = 2,
            modelName = "studymind-rag-guard",
            sources = emptyList(),
            createdAt = "2026-12-17T00:00:00Z"
        )
        val refusalEvenWithSources = refusalNoSources.copy(
            id = "m-refusal-2",
            content = "Tài liệu hiện tại không cung cấp thông tin về thời tiết hôm nay.",
            sources = listOf(sampleSource)
        )
        val groundedAnswer = ChatMessage(
            id = "m-ok",
            conversationId = "c-1",
            role = MessageRole.ASSISTANT,
            content = "Theo tài liệu, độ phức tạp trung bình của tìm kiếm nhị phân là O(log n) [1].",
            messageOrder = 4,
            modelName = "google/gemini-2.5-flash",
            sources = listOf(sampleSource),
            createdAt = "2026-12-17T00:01:00Z"
        )

        assertFalse(refusalNoSources.canCreateFlashcard)
        assertFalse(refusalEvenWithSources.canCreateFlashcard)
        assertTrue(groundedAnswer.canCreateFlashcard)
        assertFalse(refusalNoSources.canSaveAsNote)
        assertFalse(refusalEvenWithSources.canSaveAsNote)
        assertTrue(groundedAnswer.canSaveAsNote)
    }

    @Test
    fun `sendMessage failure preserves user question in composer and removes optimistic bubble`() = runTest {
        val repo = FakeChatRepository(
            conversation = readyConversation(docCount = 1),
            nextSendResult = AppResult.Error(
                AppError.Api(503, ApiErrorCode.LLM_SERVICE_ERROR, "AI_503_LLM", "Unavailable")
            )
        )
        val vm = createViewModel(repo)
        advanceUntilIdle()

        vm.onComposerTextChange("Câu hỏi quan trọng không được mất")
        vm.onSendMessage()
        advanceUntilIdle()

        assertEquals("Câu hỏi quan trọng không được mất", vm.uiState.value.composerText)
        assertTrue(vm.uiState.value.messages.isEmpty())
        assertNotNull(vm.uiState.value.inlineBannerError)
        assertFalse(vm.uiState.value.isSending)
    }

    @Test
    fun `sendMessage indeterminate timeout reconciles persisted messages via GET without auto-retry`() = runTest {
        val persistedAssistant = ChatMessage(
            id = "m-2",
            conversationId = "conv-1",
            role = MessageRole.ASSISTANT,
            content = "Server đã lưu câu trả lời lúc client timeout",
            messageOrder = 2,
            modelName = "openai/gpt-4o-mini",
            sources = emptyList(),
            createdAt = "2026-12-01T10:01:00Z"
        )
        val persistedUser = ChatMessage(
            id = "m-1",
            conversationId = "conv-1",
            role = MessageRole.USER,
            content = "Câu hỏi timeout",
            messageOrder = 1,
            modelName = null,
            sources = emptyList(),
            createdAt = "2026-12-01T10:00:50Z"
        )

        val repo = FakeChatRepository(
            conversation = readyConversation(docCount = 2),
            nextSendResult = AppResult.Error(AppError.Timeout(isIndeterminateState = true)),
            onSendTimeoutSyncMessages = listOf(persistedAssistant, persistedUser)
        )
        val vm = createViewModel(repo)
        advanceUntilIdle()

        // Multi-doc prompt chips check
        assertTrue(vm.uiState.value.contextualPromptChips.first().contains("So sánh"))

        vm.onComposerTextChange("Câu hỏi timeout")
        vm.onSendMessage()
        advanceUntilIdle()

        assertEquals(1, repo.sendCalls)
        assertEquals(2, vm.uiState.value.messages.size)
        assertEquals("m-2", vm.uiState.value.regenerableAssistantMessageId)
        assertNull(vm.uiState.value.inlineBannerError)
    }

    @Test
    fun `conversation with zero READY documents disables composer and hides regenerate`() = runTest {
        val repo = FakeChatRepository(
            conversation = Conversation(
                id = "conv-1",
                title = "Hội thoại mất tài liệu",
                documents = listOf(
                    ConversationDocument("d1", "Doc failed", "f.pdf", DocumentStatus.FAILED, 1, 0)
                ),
                messageCount = 1,
                createdAt = "",
                updatedAt = ""
            ),
            initialMessages = listOf(
                ChatMessage("m-2", "conv-1", MessageRole.ASSISTANT, "Old answer", 2, null, emptyList(), "")
            )
        )
        val vm = createViewModel(repo)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.hasReadyDocument)
        assertNull(vm.uiState.value.regenerableAssistantMessageId)

        vm.onComposerTextChange("Thử gửi")
        vm.onSendMessage()
        advanceUntilIdle()
        assertEquals(0, repo.sendCalls)
    }

    @Test
    fun `switching studyMode updates conversation state and prompt suggestions`() = runTest {
        val repo = FakeChatRepository(conversation = readyConversation(docCount = 1))
        val vm = createViewModel(repo)
        advanceUntilIdle()

        assertEquals(StudyMode.QA, vm.uiState.value.conversation?.studyMode)
        vm.onSelectStudyMode(StudyMode.SOCRATIC)
        advanceUntilIdle()

        assertEquals(StudyMode.SOCRATIC, vm.uiState.value.conversation?.studyMode)
        assertTrue(vm.uiState.value.contextualPromptChips.any { it.contains("gợi mở", ignoreCase = true) || it.contains("từng bước", ignoreCase = true) })
    }

    @Test
    fun `saving assistant message to study notes invokes NoteRepository and clears busy state`() = runTest {
        val noteRepo = RecordingNoteRepository()
        val sampleSource = MessageSource("s-1", "doc-1", "Mạng máy tính", "q-1", 5, "TCP...", 0.9, 1, 1)
        val msg = ChatMessage("msg-ai-1", "conv-1", MessageRole.ASSISTANT, "Giải thích TCP", 2, "mock-llm", listOf(sampleSource), "")
        val refusalMsg = ChatMessage(
            id = "msg-refusal",
            conversationId = "conv-1",
            role = MessageRole.ASSISTANT,
            content = "Tài liệu hiện tại không cung cấp đủ thông tin để trả lời câu hỏi này.",
            messageOrder = 4,
            modelName = "studymind-rag-guard",
            sources = emptyList(),
            createdAt = ""
        )
        val repo = FakeChatRepository(conversation = readyConversation(docCount = 1), initialMessages = listOf(msg, refusalMsg))
        val vm = ChatRoomViewModel(
            savedStateHandle = SavedStateHandle(mapOf("conversationId" to "conv-1")),
            chatRepository = repo,
            documentRepository = NoOpDocumentRepository(),
            subjectRepository = NoOpSubjectRepository(),
            flashcardRepository = NoOpFlashcardRepository(),
            noteRepository = noteRepo
        )
        advanceUntilIdle()

        vm.onSaveNoteFromMessage(refusalMsg)
        advanceUntilIdle()
        assertTrue(noteRepo.savedMessageIds.isEmpty())

        vm.onSaveNoteFromMessage(msg)
        advanceUntilIdle()

        assertEquals(listOf("msg-ai-1"), noteRepo.savedMessageIds)
        assertNull(vm.uiState.value.savingNoteMessageId)
    }

    private fun createViewModel(repo: FakeChatRepository): ChatRoomViewModel = ChatRoomViewModel(
        savedStateHandle = SavedStateHandle(mapOf("conversationId" to "conv-1")),
        chatRepository = repo,
        documentRepository = NoOpDocumentRepository(),
        subjectRepository = NoOpSubjectRepository(),
        flashcardRepository = NoOpFlashcardRepository(),
        noteRepository = NoOpNoteRepository()
    )

    private fun readyConversation(docCount: Int): Conversation = Conversation(
        id = "conv-1",
        title = "Test Chat",
        documents = (1..docCount).map {
            ConversationDocument("d$it", "Doc $it", "d$it.pdf", DocumentStatus.READY, 10, 15)
        },
        messageCount = 0,
        createdAt = "",
        updatedAt = ""
    )
}

private class FakeChatRepository(
    val conversation: Conversation,
    var initialMessages: List<ChatMessage> = emptyList(),
    var nextSendResult: AppResult<ChatMessage> = AppResult.Error(AppError.Unknown()),
    val onSendTimeoutSyncMessages: List<ChatMessage>? = null
) : ChatRepository {
    var sendCalls = 0
    private var synced = false

    override fun observeConversationsPaged(keyword: String?, documentId: String?, sort: ConversationSortOption): Flow<PagingData<Conversation>> = emptyFlow()
    override suspend fun createConversation(documentIds: List<String>, title: String?, studyMode: StudyMode): AppResult<Conversation> = AppResult.Success(conversation.copy(studyMode = studyMode))
    override suspend fun getConversationDetail(conversationId: String): AppResult<Conversation> = AppResult.Success(conversation)
    override suspend fun renameConversation(conversationId: String, newTitle: String): AppResult<Conversation> = AppResult.Success(conversation.copy(title = newTitle))
    override suspend fun updateStudyMode(conversationId: String, studyMode: StudyMode): AppResult<Conversation> = AppResult.Success(conversation.copy(studyMode = studyMode))
    override suspend fun deleteConversation(conversationId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getConversationDocuments(conversationId: String): AppResult<List<ConversationDocument>> = AppResult.Success(conversation.documents)
    override suspend fun updateConversationDocuments(conversationId: String, documentIds: List<String>): AppResult<List<ConversationDocument>> = AppResult.Success(conversation.documents)
    override suspend fun getMessagesPage(conversationId: String, page: Int, size: Int): AppResult<ChatMessagePage> {
        val list = if (synced && onSendTimeoutSyncMessages != null) onSendTimeoutSyncMessages else initialMessages
        return AppResult.Success(ChatMessagePage(list, page, 1, true))
    }
    override suspend fun getMessageDetail(messageId: String): AppResult<ChatMessage> = AppResult.Error(AppError.Unknown())
    override suspend fun getMessageSources(messageId: String): AppResult<List<MessageSource>> = AppResult.Success(emptyList())
    override suspend fun sendMessage(conversationId: String, content: String): AppResult<ChatMessage> {
        sendCalls++
        if (onSendTimeoutSyncMessages != null) synced = true
        return nextSendResult
    }
    override suspend fun regenerateMessage(messageId: String): AppResult<ChatMessage> = AppResult.Error(AppError.Unknown())
}

private class NoOpDocumentRepository : DocumentRepository {
    override fun observeDocumentsPaged(query: DocumentQuery): Flow<PagingData<DocumentItem>> = emptyFlow()
    override suspend fun getDocumentsForPicker(query: DocumentQuery): AppResult<List<DocumentItem>> = AppResult.Success(emptyList())
    override suspend fun uploadPdf(payload: PdfUploadPayload, onProgress: (Float) -> Unit): AppResult<DocumentUploadOutcome> = AppResult.Error(AppError.Unknown())
    override suspend fun getDocumentDetail(id: String): AppResult<DocumentItem> = AppResult.Error(AppError.Unknown())
    override suspend fun renameDocument(id: String, newTitle: String): AppResult<DocumentItem> = AppResult.Error(AppError.Unknown())
    override suspend fun assignDocumentSubject(id: String, subjectId: String?): AppResult<DocumentItem> = AppResult.Error(AppError.Unknown())
    override suspend fun updateReadingProgress(id: String, lastReadPage: Int): AppResult<DocumentItem> = AppResult.Error(AppError.Unknown())
    override suspend fun getDocumentStatus(id: String): AppResult<DocumentStatusSnapshot> = AppResult.Error(AppError.Unknown())
    override suspend fun triggerProcess(id: String): AppResult<DocumentProcessingTicket> = AppResult.Error(AppError.Unknown())
    override suspend fun retryProcessing(id: String): AppResult<DocumentProcessingTicket> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDocument(id: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getOrFetchPreviewPdf(documentId: String, processingVersion: Int, forceRefresh: Boolean, onProgress: (Float) -> Unit): AppResult<File> = AppResult.Error(AppError.Unknown())
    override suspend fun downloadPdfToDevice(documentId: String, fallbackFileName: String): AppResult<DownloadedPdfResult> = AppResult.Error(AppError.Unknown())
}

private class NoOpSubjectRepository : SubjectRepository {
    override fun observeSubjectsPaged(keyword: String?, sort: SubjectSortOption): Flow<PagingData<Subject>> = emptyFlow()
    override suspend fun getAllSubjects(keyword: String?): AppResult<List<Subject>> = AppResult.Success(emptyList())
    override suspend fun getSubjectDetail(id: String): AppResult<Subject> = AppResult.Error(AppError.Unknown())
    override suspend fun createSubject(name: String, description: String?, examDate: String?, targetWeeklyMinutes: Int?): AppResult<Subject> = AppResult.Error(AppError.Unknown())
    override suspend fun updateSubject(id: String, name: String?, description: String?, examDate: String?, clearExamDate: Boolean, targetWeeklyMinutes: Int?): AppResult<Subject> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteSubject(id: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class NoOpFlashcardRepository : FlashcardRepository {
    override suspend fun listDecks(documentId: String?, subjectId: String?, page: Int, size: Int): AppResult<List<FlashcardDeckSummary>> = AppResult.Success(emptyList())
    override suspend fun getDeckDetail(deckId: String): AppResult<FlashcardDeckDetail> = AppResult.Error(AppError.Unknown())
    override suspend fun createDeck(title: String, description: String?, documentId: String?, subjectId: String?): AppResult<FlashcardDeckDetail> = AppResult.Error(AppError.Unknown())
    override suspend fun updateDeck(deckId: String, title: String?, description: String?): AppResult<FlashcardDeckDetail> = AppResult.Error(AppError.Unknown())
    override suspend fun generateDeck(documentId: String?, subjectId: String?, title: String?, cardCount: Int, pageFrom: Int?, pageTo: Int?): AppResult<FlashcardDeckDetail> = AppResult.Error(AppError.Unknown())
    override suspend fun createFromMessage(messageId: String, deckId: String?, maxCards: Int): AppResult<CreatedMessageFlashcards> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDeck(deckId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun addCard(deckId: String, frontText: String, backText: String, hint: String?, sourceDocumentId: String?, sourcePageNumber: Int?): AppResult<FlashcardItem> = AppResult.Error(AppError.Unknown())
    override suspend fun updateCard(cardId: String, frontText: String, backText: String, hint: String?): AppResult<FlashcardItem> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteCard(cardId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getDueCards(deckId: String?, subjectId: String?, documentId: String?, limit: Int): AppResult<DueFlashcardsQueue> = AppResult.Success(DueFlashcardsQueue(0, emptyList()))
    override suspend fun reviewCard(cardId: String, rating: FlashcardReviewRating): AppResult<FlashcardItem> = AppResult.Error(AppError.Unknown())
}

private class RecordingNoteRepository : NoteRepository {
    val savedMessageIds = mutableListOf<String>()
    override suspend fun listBookmarks(documentId: String): AppResult<List<DocumentBookmark>> = AppResult.Success(emptyList())
    override suspend fun upsertBookmark(documentId: String, pageNumber: Int, label: String?): AppResult<DocumentBookmark> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteBookmark(documentId: String, bookmarkId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun deleteBookmarkByPage(documentId: String, pageNumber: Int): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun listNotes(documentId: String?, subjectId: String?, colorTag: NoteColorTag?, query: String?, page: Int, size: Int): AppResult<List<StudyNote>> = AppResult.Success(emptyList())
    override suspend fun getNoteDetail(noteId: String): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun createNote(title: String, content: String, documentId: String?, subjectId: String?, pageNumber: Int?, colorTag: NoteColorTag, isPinned: Boolean): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun createNoteFromMessage(messageId: String, title: String?, colorTag: NoteColorTag): AppResult<StudyNote> {
        savedMessageIds.add(messageId)
        return AppResult.Success(
            StudyNote("note-1", null, null, null, null, null, messageId, title ?: "Từ Chat", "Nội dung", colorTag, false, "", "")
        )
    }
    override suspend fun updateNote(noteId: String, title: String?, content: String?, colorTag: NoteColorTag?, isPinned: Boolean?, pageNumber: Int?, subjectId: String?): AppResult<StudyNote> = AppResult.Error(AppError.Unknown())
    override suspend fun deleteNote(noteId: String): AppResult<Unit> = AppResult.Success(Unit)
}

private class NoOpNoteRepository : NoteRepository {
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
