package com.example.studymind_frontend.feature.group4

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.paging.PagingData
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.storage.PdfCacheManager
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.data.repository.ChatRepositoryImpl
import com.example.studymind_frontend.feature.chat.domain.model.*
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import com.example.studymind_frontend.feature.chat.presentation.room.ChatRoomViewModel
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.repository.DocumentRepositoryImpl
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.model.*
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.document.domain.validation.DocumentValidation
import com.example.studymind_frontend.feature.flashcard.domain.model.*
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.note.domain.model.DocumentBookmark
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.feature.note.domain.model.StudyNote
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import com.example.studymind_frontend.feature.subject.domain.model.Subject
import com.example.studymind_frontend.feature.subject.domain.model.SubjectSortOption
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import com.example.studymind_frontend.ui.components.LatexMathFormatter
import com.example.studymind_frontend.ui.components.MarkdownBlock
import com.example.studymind_frontend.ui.components.MarkdownParser
import com.example.studymind_frontend.ui.components.MathVisualToken
import com.example.studymind_frontend.ui.components.parseInlineMarkdown
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class Group4FeaturesUnitTest {

    private lateinit var server: MockWebServer
    private lateinit var chatRepository: ChatRepositoryImpl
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
        chatRepository = ChatRepositoryImpl(
            chatApi = retrofit.create(ChatApi::class.java),
            chatAiApi = retrofit.create(ChatAiApi::class.java),
            dispatchers = testDispatchers,
            json = json
        )
        documentApi = retrofit.create(DocumentApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // --- 4.2 LaTeX Math Tests ---

    @Test
    fun `MarkdownParser extracts display math blocks for double-dollar and bracket syntax`() {
        val md = """
            Phương trình bậc hai:

            $$
            x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}
            $$

            Và công thức một dòng:
            \[ E = mc^2 \]
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        val mathBlocks = blocks.filterIsInstance<MarkdownBlock.MathBlock>()
        assertEquals(2, mathBlocks.size)
        assertTrue(mathBlocks[0].latex.contains("\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}"))
        assertEquals("E = mc^2", mathBlocks[1].latex)
    }

    @Test
    fun `LatexMathFormatter parses stacked fractions, converts Greek symbols, and avoids currency false positives`() {
        val tokens = LatexMathFormatter.parseDisplayLineTokens("x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}")
        assertEquals(2, tokens.size)
        assertTrue(tokens[0] is MathVisualToken.InlineExpr)
        assertTrue(tokens[1] is MathVisualToken.Fraction)
        val frac = tokens[1] as MathVisualToken.Fraction
        assertEquals("-b \\pm \\sqrt{b^2 - 4ac}", frac.numerator)
        assertEquals("2a", frac.denominator)

        val inlineMath = LatexMathFormatter.formatInlineLatex("\\alpha + \\beta \\le \\infty").text
        assertTrue(inlineMath.contains("α"))
        assertTrue(inlineMath.contains("β"))
        assertTrue(inlineMath.contains("≤"))
        assertTrue(inlineMath.contains("∞"))

        // Currency guard
        assertFalse(LatexMathFormatter.isLikelyInlineMath("100"))
        assertFalse(LatexMathFormatter.isLikelyInlineMath("50.00"))
        assertFalse(LatexMathFormatter.isLikelyInlineMath("100 đến "))
        assertTrue(LatexMathFormatter.isLikelyInlineMath("x^2 + 1"))

        val currencyRendered = parseInlineMarkdown(
            text = "Chi phí từ \$100 đến \$200 cho mỗi học kỳ.",
            inlineCodeBg = Color.LightGray,
            inlineCodeColor = Color.Black,
            linkColor = Color.Blue
        ).text
        assertEquals("Chi phí từ \$100 đến \$200 cho mỗi học kỳ.", currencyRendered)
    }

    @Test
    fun `LatexMathFormatter renders Random Forest multiline argmax and nested sum scripts cleanly`() {
        val multilineLatex = """
            \hat{y}
            =
            \underset{c \in Y}{\arg\max}
            \sum_{i=1}^{N_{\text{cây}}}
            \mathbf{1}(\hat{y}_i = c)
        """.trimIndent()

        // Single newlines inside $$...$$ stay on 1 equation line (only \\ breaks lines)
        val lines = LatexMathFormatter.splitDisplayEquationLines(multilineLatex)
        assertEquals(1, lines.size)

        val tokens = LatexMathFormatter.parseDisplayLineTokens(lines.first())
        assertTrue(tokens.any { it is MathVisualToken.StackedOperator && it.main.contains("arg") && it.below == "c \\in Y" })
        val sumOp = tokens.filterIsInstance<MathVisualToken.BigOperator>().firstOrNull()
        assertNotNull(sumOp)
        assertEquals("∑", sumOp!!.symbol)
        assertEquals("i=1", sumOp.lower)
        assertEquals("N_{\\text{cây}}", sumOp.upper)

        // Nested subscript inside superscript never leaks raw braces or underscores
        val formattedUpper = LatexMathFormatter.formatInlineLatex(sumOp.upper!!).text
        assertEquals("Ncây", formattedUpper)
        assertFalse(formattedUpper.contains("{"))
        assertFalse(formattedUpper.contains("_"))
    }

    // --- 4.1 SSE Streaming Tests ---

    @Test
    fun `ChatRepositoryImpl sendMessageStream parses status, sources, delta, and done SSE frames`() = runBlocking {
        val ssePayload = buildString {
            appendLine("event:status")
            appendLine("""data:{"stage":"RETRIEVING","message":"Đang tìm đoạn tài liệu liên quan..."}""")
            appendLine()
            appendLine("event:sources")
            appendLine("""data:[{"id":"src-1","documentId":"doc-1","documentName":"Giải tích","qdrantPointId":"pt-1","pageNumber":3,"excerpt":"Đạo hàm x^2 = 2x","relevanceScore":0.91,"processingVersion":1,"sourceOrder":1}]""")
            appendLine()
            appendLine("event:delta")
            appendLine("""data:{"text":"Đạo hàm của "}""")
            appendLine()
            appendLine("event:delta")
            appendLine("""data:{"text":"x^2 là 2x [1]."}""")
            appendLine()
            appendLine("event:done")
            appendLine("""data:{"id":"msg-99","conversationId":"conv-1","role":"ASSISTANT","content":"Đạo hàm của x^2 là 2x [1].","messageOrder":2,"modelName":"mock-llm","sources":[{"id":"src-1","documentId":"doc-1","documentName":"Giải tích","qdrantPointId":"pt-1","pageNumber":3,"excerpt":"Đạo hàm x^2 = 2x","relevanceScore":0.91,"processingVersion":1,"sourceOrder":1}],"createdAt":"2026-12-13T12:00:00Z"}""")
            appendLine()
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream;charset=UTF-8")
                .setBody(ssePayload)
        )

        val events = chatRepository.sendMessageStream("conv-1", "Đạo hàm x^2?").toList()
        assertEquals(5, events.size)
        assertTrue(events[0] is ChatStreamEvent.Status)
        assertTrue(events[1] is ChatStreamEvent.Sources)
        assertEquals(3, (events[1] as ChatStreamEvent.Sources).sources.first().pageNumber)
        assertEquals("Đạo hàm của ", (events[2] as ChatStreamEvent.Delta).text)
        assertEquals("x^2 là 2x [1].", (events[3] as ChatStreamEvent.Delta).text)
        assertTrue(events[4] is ChatStreamEvent.Done)
        assertEquals("msg-99", (events[4] as ChatStreamEvent.Done).message.id)
    }

    @Test
    fun `ChatRoomViewModel streams tokens and supports cancelling active stream cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val streamingRepo = StreamingStubChatRepository()
            val vm = ChatRoomViewModel(
                savedStateHandle = SavedStateHandle(mapOf("conversationId" to "conv-1")),
                chatRepository = streamingRepo,
                documentRepository = NoOpDocRepo(),
                subjectRepository = NoOpSubRepo(),
                flashcardRepository = NoOpFcRepo(),
                noteRepository = NoOpNoteRepo()
            )
            advanceUntilIdle()

            vm.onComposerTextChange("Giải thích Dijkstra")
            vm.onSendMessage()
            advanceTimeBy(120)

            assertTrue(vm.uiState.value.isSending)
            assertTrue(vm.uiState.value.streamingText.contains("Bước 1"))

            // Cancel mid-stream
            vm.onCancelStreaming()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isSending)
            assertEquals("", vm.uiState.value.streamingText)
            assertEquals("Giải thích Dijkstra", vm.uiState.value.composerText)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // --- 4.3 Multi-format PPTX & DOCX Tests ---

    @Test
    fun `DocumentValidation supports PDF, PPTX, DOCX and strips extensions for suggested titles`() {
        assertNull(DocumentValidation.validatePdfSelection("slides.pptx", DocumentSourceFormat.PPTX.mimeType, 1024))
        assertNull(DocumentValidation.validatePdfSelection("notes.docx", DocumentSourceFormat.DOCX.mimeType, 2048))
        assertNull(DocumentValidation.validatePdfSelection("book.pdf", "application/pdf", 4096))
        assertNotNull(DocumentValidation.validatePdfSelection("photo.png", "image/png", 1024))

        assertEquals("Bài giảng Chương 1", DocumentValidation.suggestTitleFromFileName("Bài giảng Chương 1.pptx"))
        assertEquals("Đề cương ôn tập", DocumentValidation.suggestTitleFromFileName("Đề cương ôn tập.docx"))
    }

    @Test
    fun `DocumentApi getDocumentPages parses structured PPTX slides response cleanly`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "success": true,
                      "data": {
                        "documentId": "doc-pptx-1",
                        "title": "Thuật toán đồ thị",
                        "sourceFormat": "PPTX",
                        "totalPages": 2,
                        "pages": [
                          {"pageNumber": 1, "pageTitle": "Slide 1: Dijkstra", "content": "## Dijkstra\nTìm đường đi ngắn nhất."},
                          {"pageNumber": 2, "pageTitle": "Slide 2: Độ phức tạp", "content": "Độ phức tạp là ${'$'}O((V+E)\\log V)${'$'}."}
                        ]
                      }
                    }
                    """.trimIndent()
                )
        )

        val res = documentApi.getDocumentPages("doc-pptx-1")
        assertTrue(res.isSuccessful)
        val payload = res.body()?.data
        assertNotNull(payload)
        assertEquals("PPTX", payload!!.sourceFormat)
        assertEquals(2, payload.pages.size)
        assertEquals("Slide 1: Dijkstra", payload.pages[0].pageTitle)
    }
}

private class StreamingStubChatRepository : ChatRepository {
    private val conv = Conversation(
        id = "conv-1",
        title = "Streaming Test",
        documents = listOf(ConversationDocument("d1", "Doc 1", "d1.pdf", DocumentStatus.READY, 10, 5)),
        messageCount = 0,
        createdAt = "",
        updatedAt = ""
    )

    override fun observeConversationsPaged(keyword: String?, documentId: String?, sort: ConversationSortOption): Flow<PagingData<Conversation>> = emptyFlow()
    override suspend fun createConversation(documentIds: List<String>, title: String?, studyMode: StudyMode) = AppResult.Success(conv)
    override suspend fun getConversationDetail(conversationId: String) = AppResult.Success(conv)
    override suspend fun renameConversation(conversationId: String, newTitle: String) = AppResult.Success(conv)
    override suspend fun updateStudyMode(conversationId: String, studyMode: StudyMode) = AppResult.Success(conv)
    override suspend fun deleteConversation(conversationId: String) = AppResult.Success(Unit)
    override suspend fun getConversationDocuments(conversationId: String) = AppResult.Success(conv.documents)
    override suspend fun updateConversationDocuments(conversationId: String, documentIds: List<String>) = AppResult.Success(conv.documents)
    override suspend fun getMessagesPage(conversationId: String, page: Int, size: Int) = AppResult.Success(ChatMessagePage(emptyList(), 0, 1, true))
    override suspend fun getMessageDetail(messageId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun getMessageSources(messageId: String) = AppResult.Success(emptyList<MessageSource>())
    override suspend fun sendMessage(conversationId: String, content: String) = AppResult.Error(AppError.Unknown())
    override suspend fun regenerateMessage(messageId: String) = AppResult.Error(AppError.Unknown())

    override fun sendMessageStream(conversationId: String, content: String): Flow<ChatStreamEvent> = flow {
        emit(ChatStreamEvent.Status("GENERATING", "Đang tổng hợp..."))
        delay(50)
        emit(ChatStreamEvent.Delta("Bước 1: Khởi tạo khoảng cách"))
        delay(5000)
        emit(ChatStreamEvent.Delta(" và cập nhật đỉnh kề."))
    }
}

private class NoOpDocRepo : DocumentRepository {
    override fun observeDocumentsPaged(query: DocumentQuery): Flow<PagingData<DocumentItem>> = emptyFlow()
    override suspend fun getDocumentsForPicker(query: DocumentQuery) = AppResult.Success(emptyList<DocumentItem>())
    override suspend fun uploadPdf(payload: PdfUploadPayload, onProgress: (Float) -> Unit) = AppResult.Error(AppError.Unknown())
    override suspend fun getDocumentDetail(id: String) = AppResult.Error(AppError.Unknown())
    override suspend fun renameDocument(id: String, newTitle: String) = AppResult.Error(AppError.Unknown())
    override suspend fun assignDocumentSubject(id: String, subjectId: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateReadingProgress(id: String, lastReadPage: Int) = AppResult.Error(AppError.Unknown())
    override suspend fun getDocumentStatus(id: String) = AppResult.Error(AppError.Unknown())
    override suspend fun triggerProcess(id: String) = AppResult.Error(AppError.Unknown())
    override suspend fun retryProcessing(id: String) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDocument(id: String) = AppResult.Success(Unit)
    override suspend fun getOrFetchPreviewPdf(documentId: String, processingVersion: Int, forceRefresh: Boolean, onProgress: (Float) -> Unit) = AppResult.Error(AppError.Unknown())
    override suspend fun downloadPdfToDevice(documentId: String, fallbackFileName: String) = AppResult.Error(AppError.Unknown())
}

private class NoOpSubRepo : SubjectRepository {
    override fun observeSubjectsPaged(keyword: String?, sort: SubjectSortOption): Flow<PagingData<Subject>> = emptyFlow()
    override suspend fun getAllSubjects(keyword: String?) = AppResult.Success(emptyList<Subject>())
    override suspend fun getSubjectDetail(id: String) = AppResult.Error(AppError.Unknown())
    override suspend fun createSubject(name: String, description: String?, examDate: String?, targetWeeklyMinutes: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateSubject(id: String, name: String?, description: String?, examDate: String?, clearExamDate: Boolean, targetWeeklyMinutes: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteSubject(id: String) = AppResult.Success(Unit)
}

private class NoOpFcRepo : FlashcardRepository {
    override suspend fun listDecks(documentId: String?, subjectId: String?, page: Int, size: Int) = AppResult.Success(emptyList<FlashcardDeckSummary>())
    override suspend fun getDeckDetail(deckId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun createDeck(title: String, description: String?, documentId: String?, subjectId: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateDeck(deckId: String, title: String?, description: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun generateDeck(documentId: String?, subjectId: String?, title: String?, cardCount: Int, pageFrom: Int?, pageTo: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun createFromMessage(messageId: String, deckId: String?, maxCards: Int) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteDeck(deckId: String) = AppResult.Success(Unit)
    override suspend fun addCard(deckId: String, frontText: String, backText: String, hint: String?, sourceDocumentId: String?, sourcePageNumber: Int?) = AppResult.Error(AppError.Unknown())
    override suspend fun updateCard(cardId: String, frontText: String, backText: String, hint: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteCard(cardId: String) = AppResult.Success(Unit)
    override suspend fun getDueCards(deckId: String?, subjectId: String?, documentId: String?, limit: Int) = AppResult.Success(DueFlashcardsQueue(0, emptyList()))
    override suspend fun reviewCard(cardId: String, rating: FlashcardReviewRating) = AppResult.Error(AppError.Unknown())
}

private class NoOpNoteRepo : NoteRepository {
    override suspend fun listBookmarks(documentId: String) = AppResult.Success(emptyList<DocumentBookmark>())
    override suspend fun upsertBookmark(documentId: String, pageNumber: Int, label: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteBookmark(documentId: String, bookmarkId: String) = AppResult.Success(Unit)
    override suspend fun deleteBookmarkByPage(documentId: String, pageNumber: Int) = AppResult.Success(Unit)
    override suspend fun listNotes(documentId: String?, subjectId: String?, colorTag: NoteColorTag?, query: String?, page: Int, size: Int) = AppResult.Success(emptyList<StudyNote>())
    override suspend fun getNoteDetail(noteId: String) = AppResult.Error(AppError.Unknown())
    override suspend fun createNote(title: String, content: String, documentId: String?, subjectId: String?, pageNumber: Int?, colorTag: NoteColorTag, isPinned: Boolean) = AppResult.Error(AppError.Unknown())
    override suspend fun createNoteFromMessage(messageId: String, title: String?, colorTag: NoteColorTag) = AppResult.Error(AppError.Unknown())
    override suspend fun updateNote(noteId: String, title: String?, content: String?, colorTag: NoteColorTag?, isPinned: Boolean?, pageNumber: Int?, subjectId: String?) = AppResult.Error(AppError.Unknown())
    override suspend fun deleteNote(noteId: String) = AppResult.Success(Unit)
}
