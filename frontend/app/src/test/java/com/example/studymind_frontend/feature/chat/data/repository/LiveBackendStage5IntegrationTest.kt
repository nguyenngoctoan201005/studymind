package com.example.studymind_frontend.feature.chat.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.config.AppConfig
import com.example.studymind_frontend.core.network.AuthInterceptor
import com.example.studymind_frontend.core.network.AuthRefreshApi
import com.example.studymind_frontend.core.network.TokenAuthenticator
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.core.security.SessionManager
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.core.storage.DefaultPdfCacheManager
import com.example.studymind_frontend.feature.auth.data.remote.AuthApi
import com.example.studymind_frontend.feature.auth.data.remote.UserApi
import com.example.studymind_frontend.feature.auth.data.repository.AuthRepositoryImpl
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryAiApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryApi
import com.example.studymind_frontend.feature.document.data.repository.DocumentRepositoryImpl
import com.example.studymind_frontend.feature.document.data.repository.DocumentSummaryRepositoryImpl
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * End-to-end integration tests for Stage 5 against a live StudyMind Backend.
 * Skipped automatically unless `-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/` is provided.
 */
class LiveBackendStage5IntegrationTest {

    private var tempDir: File? = null

    @Before
    fun setUp() {
        val baseUrl = System.getProperty("studymind.liveBackendUrl")
        Assume.assumeTrue("Skipping live backend Stage 5 test", !baseUrl.isNullOrBlank())
        tempDir = Files.createTempDirectory("studymind_live_stage5_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir?.deleteRecursively()
    }

    @Test
    fun `live backend conversation CRUD, multi-document scope management, filter by documentId, and empty history`() = runBlocking {
        val env = buildLiveEnv()
        val doc1 = uploadAndWaitReady(env, "doc1", "QuickSort uses divide and conquer partitioning with average O(n log n) complexity.")
        val doc2 = uploadAndWaitReady(env, "doc2", "MergeSort splits arrays in half and merges sorted halves stably in O(n log n) time.")

        try {
            // 1. Create single-doc conversation
            val createdRes = env.chatRepo.createConversation(listOf(doc1.id), "So sanh Sap xep")
            assertTrue("Create conversation failed: $createdRes", createdRes is AppResult.Success)
            val conv = (createdRes as AppResult.Success).data
            assertEquals(1, conv.documents.size)
            assertEquals(doc1.id, conv.documents.first().id)

            // 2. Filter conversations by documentId (S06 Tab 3)
            val listByDoc = env.chatApi.listConversations(documentId = doc1.id)
            assertTrue(listByDoc.isSuccessful)
            assertEquals(1, listByDoc.body()?.data?.content?.size)

            // 3. Expand multi-document scope (PUT /conversations/{id}/documents -> 2 READY docs)
            val updatedDocsRes = env.chatRepo.updateConversationDocuments(conv.id, listOf(doc1.id, doc2.id))
            assertTrue("Update docs failed: $updatedDocsRes", updatedDocsRes is AppResult.Success)
            assertEquals(2, (updatedDocsRes as AppResult.Success).data.size)

            val fetchedDocsRes = env.chatRepo.getConversationDocuments(conv.id)
            assertTrue(fetchedDocsRes is AppResult.Success)
            assertEquals(2, (fetchedDocsRes as AppResult.Success).data.size)

            // 4. Rename conversation (PATCH /conversations/{id})
            val renamedRes = env.chatRepo.renameConversation(conv.id, "So sanh QuickSort va MergeSort")
            assertTrue(renamedRes is AppResult.Success)
            assertEquals("So sanh QuickSort va MergeSort", (renamedRes as AppResult.Success).data.title)

            // 5. Fetch paginated message history sorted newest-first
            val historyRes = env.chatRepo.getMessagesPage(conv.id, page = 0, size = 20)
            assertTrue(historyRes is AppResult.Success)
            assertTrue((historyRes as AppResult.Success).data.messages.isEmpty())

            // 6. Delete conversation -> 204 No Content, documents remain intact
            assertTrue(env.chatRepo.deleteConversation(conv.id) is AppResult.Success)
            assertTrue(env.documentRepo.getDocumentDetail(doc1.id) is AppResult.Success)
            assertTrue(env.documentRepo.getDocumentDetail(doc2.id) is AppResult.Success)
        } finally {
            env.documentRepo.deleteDocument(doc1.id)
            env.documentRepo.deleteDocument(doc2.id)
        }
    }

    @Test
    fun `live backend single-doc RAG, multi-doc RAG, citations, history, regenerate, and out-of-scope fallback`(): Unit =
        runBlocking {
            val env = buildLiveEnv()
            val quickSortText = "QuickSort partitions an array around a pivot element with average time complexity O(n log n) and O(log n) auxiliary stack space."
            val mergeSortText = "MergeSort divides an array into halves and merges sorted halves stably in O(n log n) time requiring O(n) auxiliary space."
            val doc1 = uploadAndWaitReady(env, "quicksort", quickSortText)
            val doc2 = uploadAndWaitReady(env, "mergesort", mergeSortText)

            var convSingleId: String? = null
            var convMultiId: String? = null
            try {
                // 1. Single-document RAG Q&A (LLM Call #1)
                val convSingle = (env.chatRepo.createConversation(listOf(doc1.id), "Single Doc RAG") as AppResult.Success).data
                convSingleId = convSingle.id

                val singleAskRes = env.chatRepo.sendMessage(
                    convSingle.id,
                    "What is the average time complexity and auxiliary stack space of QuickSort?"
                )
                assertTrue("Single-doc RAG failed: $singleAskRes", singleAskRes is AppResult.Success)
                val singleAnswer = (singleAskRes as AppResult.Success).data
                assertEquals(MessageRole.ASSISTANT, singleAnswer.role)
                assertTrue(singleAnswer.content.isNotBlank())
                assertTrue(
                    "Single-doc answer should reflect QuickSort PDF content: ${singleAnswer.content}",
                    singleAnswer.content.contains("log", ignoreCase = true) ||
                        singleAnswer.content.contains("QuickSort", ignoreCase = true)
                )
                assertTrue("Expected citations for single-doc RAG", singleAnswer.sources.isNotEmpty())
                val singleCitation = singleAnswer.sources.first()
                assertEquals(doc1.id, singleCitation.documentId)
                assertEquals(doc1.title, singleCitation.documentName)
                assertEquals(1, singleCitation.pageNumber)
                assertTrue(
                    "Citation excerpt must match QuickSort PDF text: ${singleCitation.excerpt}",
                    singleCitation.excerpt.contains("QuickSort", ignoreCase = true)
                )

                val singleHistory = (env.chatRepo.getMessagesPage(convSingle.id, page = 0, size = 10) as AppResult.Success).data
                assertEquals(2, singleHistory.messages.size)
                assertEquals(MessageRole.ASSISTANT, singleHistory.messages[0].role)
                assertEquals(MessageRole.USER, singleHistory.messages[1].role)
                println("[Stage5-Live] Single-doc RAG OK model=${singleAnswer.modelName} sources=${singleAnswer.sources.size}")

                // 2. Multi-document RAG Q&A (LLM Call #2)
                val convMulti = (env.chatRepo.createConversation(listOf(doc1.id, doc2.id), "Multi Doc RAG") as AppResult.Success).data
                convMultiId = convMulti.id

                val multiAskRes = env.chatRepo.sendMessage(
                    convMulti.id,
                    "Compare the auxiliary space complexity of QuickSort and MergeSort."
                )
                assertTrue("Multi-doc RAG failed: $multiAskRes", multiAskRes is AppResult.Success)
                val multiAnswer = (multiAskRes as AppResult.Success).data
                assertEquals(MessageRole.ASSISTANT, multiAnswer.role)
                assertTrue(multiAnswer.content.isNotBlank())
                assertTrue("Expected citations for multi-doc RAG", multiAnswer.sources.isNotEmpty())
                val allowedDocIds = setOf(doc1.id, doc2.id)
                val allowedTitles = setOf(doc1.title, doc2.title)
                for (src in multiAnswer.sources) {
                    assertTrue("Unexpected citation documentId=${src.documentId}", src.documentId in allowedDocIds)
                    assertTrue("Unexpected citation name=${src.documentName}", src.documentName in allowedTitles)
                    assertEquals(1, src.pageNumber)
                    assertTrue("Citation excerpt must not be blank", src.excerpt.isNotBlank())
                }

                // Verify GET /messages/{id}/sources matches
                val sourcesRes = env.chatRepo.getMessageSources(multiAnswer.id)
                assertTrue("GET /messages/{id}/sources failed: $sourcesRes", sourcesRes is AppResult.Success)
                assertEquals(multiAnswer.sources.size, (sourcesRes as AppResult.Success).data.size)

                // Verify message history persisted newest-first without duplicates
                val multiHistory = (env.chatRepo.getMessagesPage(convMulti.id, page = 0, size = 10) as AppResult.Success).data
                assertEquals(2, multiHistory.messages.size)
                assertEquals(MessageRole.ASSISTANT, multiHistory.messages[0].role)
                assertEquals(MessageRole.USER, multiHistory.messages[1].role)
                println("[Stage5-Live] Multi-doc RAG OK model=${multiAnswer.modelName} sources=${multiAnswer.sources.size}")

                // 3. Regenerate latest ASSISTANT message (LLM Call #3) — must NOT duplicate messages
                val regenRes = env.chatRepo.regenerateMessage(multiAnswer.id)
                assertTrue("Regenerate failed: $regenRes", regenRes is AppResult.Success)
                val regenerated = (regenRes as AppResult.Success).data
                assertEquals(MessageRole.ASSISTANT, regenerated.role)
                assertTrue(regenerated.content.isNotBlank())

                val afterRegenHistory = (env.chatRepo.getMessagesPage(convMulti.id, page = 0, size = 10) as AppResult.Success).data
                assertEquals("Regenerate must not create duplicate messages", 2, afterRegenHistory.messages.size)
                assertEquals(regenerated.id, afterRegenHistory.messages[0].id)
                println("[Stage5-Live] Regenerate OK model=${regenerated.modelName} len=${regenerated.content.length}")

                // 4. Out-of-scope / unanswerable question fallback check
                val fallbackRes = env.chatRepo.sendMessage(
                    convMulti.id,
                    "What is the boiling point of liquid helium in Kelvin on Jupiter?"
                )
                assertTrue("Fallback question failed: $fallbackRes", fallbackRes is AppResult.Success)
                val fallbackAnswer = (fallbackRes as AppResult.Success).data
                assertEquals(MessageRole.ASSISTANT, fallbackAnswer.role)
                assertTrue("Fallback answer must not be blank", fallbackAnswer.content.isNotBlank())
                assertTrue(
                    "Expected empty sources for completely unrelated question, got ${fallbackAnswer.sources.size}",
                    fallbackAnswer.sources.isEmpty()
                )

                val finalHistory = (env.chatRepo.getMessagesPage(convMulti.id, page = 0, size = 10) as AppResult.Success).data
                assertEquals("Expected exact 4 messages (2 Q&A pairs) without duplicates", 4, finalHistory.messages.size)
                println("[Stage5-Live] Fallback OK sources=${fallbackAnswer.sources.size} content='${fallbackAnswer.content.take(120)}'")
            } finally {
                convSingleId?.let { env.chatRepo.deleteConversation(it) }
                convMultiId?.let { env.chatRepo.deleteConversation(it) }
                env.documentRepo.deleteDocument(doc1.id)
                env.documentRepo.deleteDocument(doc2.id)
            }
            Unit
        }

    private data class LiveEnv(
        val authRepo: AuthRepositoryImpl,
        val documentRepo: DocumentRepositoryImpl,
        val summaryRepo: DocumentSummaryRepositoryImpl,
        val chatApi: ChatApi,
        val chatRepo: ChatRepositoryImpl
    )

    private fun buildLiveEnv(): LiveEnv {
        val baseUrl = requireNotNull(System.getProperty("studymind.liveBackendUrl"))
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }
        val mediaType = "application/json; charset=UTF-8".toMediaType()
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = Dispatchers.Unconfined
            override val io: CoroutineDispatcher = Dispatchers.IO
            override val default: CoroutineDispatcher = Dispatchers.Default
        }

        val tokenStorage = Stage5LiveTokenStorage()
        val pdfCache = DefaultPdfCacheManager(requireNotNull(tempDir))
        val sessionManager = SessionManager(tokenStorage, pdfCache)
        val deviceSaver = object : PdfDeviceSaver {
            override fun savePdfStream(
                fileName: String,
                inputStream: InputStream,
                mimeType: String
            ): DownloadedPdfResult {
                val bytes = inputStream.readBytes()
                return DownloadedPdfResult(fileName, fileName, bytes.size.toLong())
            }
        }

        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()
        val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)
        val authenticator = TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json)
        val authInterceptor = AuthInterceptor(tokenStorage)

        val defaultClient = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .authenticator(authenticator)
            .build()
        val aiClient = OkHttpClient.Builder()
            .connectTimeout(AppConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(AppConfig.AI_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(AppConfig.AI_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(AppConfig.AI_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .addInterceptor(authInterceptor)
            .authenticator(authenticator)
            .build()

        val defaultRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(defaultClient)
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()
        val aiRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(aiClient)
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()

        val authRepo = AuthRepositoryImpl(
            authApi = defaultRetrofit.create(AuthApi::class.java),
            userApi = defaultRetrofit.create(UserApi::class.java),
            authRefreshApi = refreshApi,
            sessionManager = sessionManager,
            dispatchers = dispatchers,
            json = json
        )
        val suffix = UUID.randomUUID().toString().substring(0, 8)
        val email = "android.stage5.$suffix@studymind.dev"
        val password = "StudyMind@${suffix}1A"
        runBlocking {
            assertTrue(authRepo.register("Stage Five Tester", email, password) is AppResult.Success)
            assertTrue(authRepo.login(email, password) is AppResult.Success)
        }

        val chatApi = defaultRetrofit.create(ChatApi::class.java)
        return LiveEnv(
            authRepo = authRepo,
            documentRepo = DocumentRepositoryImpl(
                documentApi = defaultRetrofit.create(DocumentApi::class.java),
                pdfCacheManager = pdfCache,
                tokenStorage = tokenStorage,
                pdfDeviceSaver = deviceSaver,
                dispatchers = dispatchers,
                json = json
            ),
            summaryRepo = DocumentSummaryRepositoryImpl(
                summaryApi = defaultRetrofit.create(DocumentSummaryApi::class.java),
                summaryAiApi = aiRetrofit.create(DocumentSummaryAiApi::class.java),
                dispatchers = dispatchers,
                json = json
            ),
            chatApi = chatApi,
            chatRepo = ChatRepositoryImpl(
                chatApi = chatApi,
                chatAiApi = aiRetrofit.create(ChatAiApi::class.java),
                dispatchers = dispatchers,
                json = json
            )
        )
    }

    private suspend fun uploadAndWaitReady(
        env: LiveEnv,
        tag: String,
        bodyText: String
    ): com.example.studymind_frontend.feature.document.domain.model.DocumentItem {
        val pdfBytes = buildPdfBytes(bodyText)
        val uploadRes = env.documentRepo.uploadPdf(
            payload = PdfUploadPayload(
                fileName = "$tag.pdf",
                mimeType = "application/pdf",
                sizeBytes = pdfBytes.size.toLong(),
                title = "Document $tag",
                subjectId = null,
                openStream = { ByteArrayInputStream(pdfBytes) }
            ),
            onProgress = {}
        )
        assertTrue("Upload $tag failed: $uploadRes", uploadRes is AppResult.Success)
        val doc = ((uploadRes as AppResult.Success).data as DocumentUploadOutcome.Completed).document

        var status = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
        var polls = 0
        while ((status.status == DocumentStatus.UPLOADED || status.status == DocumentStatus.PROCESSING) && polls < 30) {
            delay(1_500L)
            status = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
            polls++
        }
        assertEquals("Doc $tag failed: ${status.errorMessage}", DocumentStatus.READY, status.status)
        return doc
    }

    private fun buildPdfBytes(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun writeStr(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        val escaped = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        val content = "BT /F1 12 Tf 72 720 Td ($escaped) Tj ET\n"

        writeStr("%PDF-1.4\n")
        offsets += out.size(); writeStr("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        offsets += out.size(); writeStr("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        offsets += out.size(); writeStr("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n")
        offsets += out.size(); writeStr("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")
        offsets += out.size(); writeStr("5 0 obj\n<< /Length ${content.length} >>\nstream\n${content}endstream\nendobj\n")
        val xrefOffset = out.size()
        writeStr("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        for (offset in offsets) writeStr(String.format("%010d 00000 n \n", offset))
        writeStr("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }
}

private class Stage5LiveTokenStorage : TokenStorage {
    private var tokens: AuthTokens? = null
    private var userId: String? = null
    override suspend fun getTokens(): AuthTokens? = tokens
    override suspend fun getAccessToken(): String? = tokens?.accessToken
    override suspend fun getRefreshToken(): String? = tokens?.refreshToken
    override suspend fun getActiveUserId(): String? = userId
    override suspend fun saveTokens(tokens: AuthTokens, userId: String?) {
        this.tokens = tokens
        if (userId != null) this.userId = userId
    }
    override suspend fun setActiveUserId(userId: String) { this.userId = userId }
    override suspend fun clear() { tokens = null; userId = null }
}
