package com.example.studymind_frontend.feature.document.data.repository

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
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
import com.example.studymind_frontend.feature.chat.data.repository.ChatRepositoryImpl
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryAiApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryApi
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
 * End-to-end integration tests for Stage 4 against a live StudyMind Backend.
 * Skipped automatically unless `-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/` is provided.
 */
class LiveBackendStage4IntegrationTest {

    private var tempDir: File? = null

    @Before
    fun setUp() {
        val baseUrl = System.getProperty("studymind.liveBackendUrl")
        Assume.assumeTrue("Skipping live backend Stage 4 test", !baseUrl.isNullOrBlank())
        tempDir = Files.createTempDirectory("studymind_live_stage4_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir?.deleteRecursively()
    }

    @Test
    fun `live backend JWT preview PDF, download PDF, READY indexing, and GET summary 404`() = runBlocking {
        val env = buildLiveEnv()
        val (doc, pdfBytes) = uploadAndWaitReady(env)
        try {
            // 1. JWT Preview PDF (stream -> cache -> cache hit)
            val previewResult = env.documentRepo.getOrFetchPreviewPdf(doc.id, doc.processingVersion)
            assertTrue("Preview PDF failed: $previewResult", previewResult is AppResult.Success)
            val cachedFile = (previewResult as AppResult.Success).data
            assertTrue(cachedFile.exists() && cachedFile.length() == pdfBytes.size.toLong())
            assertEquals("%PDF-", String(cachedFile.readBytes().copyOfRange(0, 5), Charsets.US_ASCII))

            val cacheHit = env.documentRepo.getOrFetchPreviewPdf(doc.id, doc.processingVersion)
            assertTrue(cacheHit is AppResult.Success)
            assertEquals(cachedFile.canonicalPath, (cacheHit as AppResult.Success).data.canonicalPath)

            // 2. JWT Download PDF (RFC 5987 Content-Disposition filename + exact bytes)
            val downloadResult = env.documentRepo.downloadPdfToDevice(doc.id, doc.fileName)
            assertTrue("Download PDF failed: $downloadResult", downloadResult is AppResult.Success)
            val downloaded = (downloadResult as AppResult.Success).data
            assertEquals(doc.fileName, downloaded.fileName)
            assertEquals(pdfBytes.size.toLong(), downloaded.bytesWritten)

            // 3. GET summary on READY doc before generation -> 404 DOC_404_SUMMARY (no LLM call)
            val beforeGen = env.summaryRepo.getSummary(doc.id, SummaryType.SHORT)
            assertTrue(beforeGen is AppResult.Error)
            assertEquals(
                ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND,
                ((beforeGen as AppResult.Error).error as AppError.Api).errorCode
            )
        } finally {
            env.documentRepo.deleteDocument(doc.id)
        }
    }

    @Test
    fun `live backend delete single summary type and delete all without OpenRouter dependency`(): Unit =
        runBlocking {
            val env = buildLiveEnv()
            val (doc, pdfBytes) = uploadAndWaitReady(env)
            val initialStatus = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
            var convId: String? = null
            try {
                // Create a linked conversation to confirm DELETE summaries does not affect conversations
                val convRes = env.chatRepo.createConversation(listOf(doc.id), "Stage4 Delete Isolation")
                assertTrue("Create linked conversation failed: $convRes", convRes is AppResult.Success)
                convId = (convRes as AppResult.Success).data.id

                // Seed valid SHORT, DETAILED, KEY_POINTS rows in isolated test DB (0 LLM calls)
                seedSummaryFixturesInPostgres(
                    documentId = doc.id,
                    processingVersion = initialStatus.processingVersion,
                    types = listOf(SummaryType.SHORT, SummaryType.DETAILED, SummaryType.KEY_POINTS)
                )

                // Confirm all 3 summaries are readable via GET /summary before deletion
                for (type in listOf(SummaryType.SHORT, SummaryType.DETAILED, SummaryType.KEY_POINTS)) {
                    val preGet = env.summaryRepo.getSummary(doc.id, type)
                    assertTrue("Expected seeded $type summary via GET: $preGet", preGet is AppResult.Success)
                }

                // 1. DELETE single type (SHORT) -> 204; SHORT gone (404), DETAILED & KEY_POINTS intact
                val deleteShortRes = env.summaryRepo.deleteSummary(doc.id, SummaryType.SHORT)
                assertTrue("DELETE SHORT failed: $deleteShortRes", deleteShortRes is AppResult.Success)

                val shortAfterSingleDelete = env.summaryRepo.getSummary(doc.id, SummaryType.SHORT)
                assertTrue("Expected 404 after DELETE SHORT", shortAfterSingleDelete is AppResult.Error)
                assertEquals(
                    ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND,
                    ((shortAfterSingleDelete as AppResult.Error).error as AppError.Api).errorCode
                )
                assertTrue(
                    "DETAILED must remain intact after single-type DELETE",
                    env.summaryRepo.getSummary(doc.id, SummaryType.DETAILED) is AppResult.Success
                )
                assertTrue(
                    "KEY_POINTS must remain intact after single-type DELETE",
                    env.summaryRepo.getSummary(doc.id, SummaryType.KEY_POINTS) is AppResult.Success
                )
                println("[Stage4-Delete] Single-type DELETE (SHORT) PASSED; DETAILED & KEY_POINTS preserved")

                // 2. DELETE ALL summaries (summaryType = null) -> 204; SHORT, DETAILED, KEY_POINTS all 404
                val deleteAllRes = env.summaryRepo.deleteSummary(doc.id, summaryType = null)
                assertTrue("DELETE all summaries failed: $deleteAllRes", deleteAllRes is AppResult.Success)

                for (type in listOf(SummaryType.SHORT, SummaryType.DETAILED, SummaryType.KEY_POINTS)) {
                    val afterDeleteAll = env.summaryRepo.getSummary(doc.id, type)
                    assertTrue("Expected 404 for $type after DELETE all", afterDeleteAll is AppResult.Error)
                    assertEquals(
                        ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND,
                        ((afterDeleteAll as AppResult.Error).error as AppError.Api).errorCode
                    )
                }

                // 3. Verify PDF file, indexed vectors (READY + totalChunks), and conversation are untouched
                val pdfAfter = env.documentRepo.getOrFetchPreviewPdf(doc.id, initialStatus.processingVersion, forceRefresh = true)
                assertTrue("PDF preview must remain intact after DELETE summaries: $pdfAfter", pdfAfter is AppResult.Success)
                assertEquals(pdfBytes.size.toLong(), (pdfAfter as AppResult.Success).data.length())

                val statusAfter = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
                assertEquals(DocumentStatus.READY, statusAfter.status)
                assertEquals(initialStatus.totalChunks, statusAfter.totalChunks)

                val convAfter = env.chatRepo.getConversationDetail(requireNotNull(convId))
                assertTrue("Linked conversation must remain intact after DELETE summaries: $convAfter", convAfter is AppResult.Success)
                assertEquals(1, (convAfter as AppResult.Success).data.documents.size)
                println("[Stage4-Delete] DELETE-all PASSED; PDF, READY/vectors (chunks=${statusAfter.totalChunks}), and conversation intact")
            } finally {
                convId?.let { env.chatRepo.deleteConversation(it) }
                env.documentRepo.deleteDocument(doc.id)
            }
            Unit
        }

    @Test
    fun `live backend real LLM regenerate SHORT summary and verify persisted in DB`(): Unit =
        runBlocking {
            val env = buildLiveEnv()
            val (doc, _) = uploadAndWaitReady(env)
            val status = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
            try {
                // Seed an existing SHORT summary in DB so regenerate=true uses only 1 real LLM call
                seedSummaryFixturesInPostgres(
                    documentId = doc.id,
                    processingVersion = status.processingVersion,
                    types = listOf(SummaryType.SHORT)
                )

                val initialRes = env.summaryRepo.getSummary(doc.id, SummaryType.SHORT)
                assertTrue("Seeded initial SHORT summary not readable: $initialRes", initialRes is AppResult.Success)
                val initial = (initialRes as AppResult.Success).data
                println("[Stage4-Regen] Existing SHORT before regenerate: id=${initial.id} model=${initial.modelName} updatedAt=${initial.updatedAt}")

                // Single real LLM call with regenerate = true
                val regenRes = env.summaryRepo.generateSummary(
                    documentId = doc.id,
                    summaryType = SummaryType.SHORT,
                    regenerate = true
                )
                assertTrue("Regenerate SHORT failed: $regenRes", regenRes is AppResult.Success)
                val regenerated = (regenRes as AppResult.Success).data
                assertEquals(SummaryType.SHORT, regenerated.summaryType)
                assertTrue("Regenerated content must not be blank", regenerated.content.isNotBlank())
                assertNotEquals("Regenerated content must replace previous summary", initial.content, regenerated.content)
                assertNotEquals("Regenerated modelName must come from real LLM", initial.modelName, regenerated.modelName)
                assertFalse("Regenerated summary must not be stale", regenerated.stale)
                println("[Stage4-Regen] Regenerated SHORT model=${regenerated.modelName} updatedAt=${regenerated.updatedAt} len=${regenerated.content.length}")

                // Verify regenerated summary persisted accurately in DB via GET /summary
                val fetchedRes = env.summaryRepo.getSummary(doc.id, SummaryType.SHORT)
                assertTrue("GET /summary after regenerate failed: $fetchedRes", fetchedRes is AppResult.Success)
                val fetched = (fetchedRes as AppResult.Success).data
                assertEquals(regenerated.id, fetched.id)
                assertEquals(regenerated.content, fetched.content)
                assertEquals(regenerated.modelName, fetched.modelName)
                assertEquals(regenerated.updatedAt, fetched.updatedAt)
                assertFalse(fetched.stale)
            } finally {
                env.documentRepo.deleteDocument(doc.id)
            }
            Unit
        }

    private data class LiveEnv(
        val authRepo: AuthRepositoryImpl,
        val documentRepo: DocumentRepositoryImpl,
        val summaryRepo: DocumentSummaryRepositoryImpl,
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

        val tokenStorage = Stage4LiveTokenStorage()
        val pdfCache = DefaultPdfCacheManager(requireNotNull(tempDir))
        val sessionManager = SessionManager(tokenStorage, pdfCache)
        val downloadsDir = File(requireNotNull(tempDir), "downloads").apply { mkdirs() }
        val deviceSaver = object : PdfDeviceSaver {
            override fun savePdfStream(
                fileName: String,
                inputStream: InputStream,
                mimeType: String
            ): DownloadedPdfResult {
                val out = File(downloadsDir, fileName)
                val bytes = inputStream.readBytes()
                out.writeBytes(bytes)
                return DownloadedPdfResult(fileName, out.absolutePath, bytes.size.toLong())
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

        return LiveEnv(
            authRepo = AuthRepositoryImpl(
                authApi = defaultRetrofit.create(AuthApi::class.java),
                userApi = defaultRetrofit.create(UserApi::class.java),
                authRefreshApi = refreshApi,
                sessionManager = sessionManager,
                dispatchers = dispatchers,
                json = json
            ),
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
            chatRepo = ChatRepositoryImpl(
                chatApi = defaultRetrofit.create(ChatApi::class.java),
                chatAiApi = aiRetrofit.create(ChatAiApi::class.java),
                dispatchers = dispatchers,
                json = json
            )
        )
    }

    private fun seedSummaryFixturesInPostgres(
        documentId: String,
        processingVersion: Int,
        types: List<SummaryType>
    ) {
        // Validate UUID format strictly before composing isolated test fixture SQL
        val docUuid = UUID.fromString(documentId).toString()
        val safeVersion = processingVersion.coerceAtLeast(1)
        val sqlStatements = types.joinToString(" ") { type ->
            val rowId = UUID.randomUUID().toString()
            val content = "Seeded isolated test summary for ${type.name} (BST overview)."
            "INSERT INTO document_summaries (id, document_id, summary_type, content, model_name, processing_version, created_at, updated_at) " +
                "VALUES ('$rowId', '$docUuid', '${type.name}', '$content', 'fixture-seed-model', $safeVersion, NOW() - INTERVAL '1 minute', NOW() - INTERVAL '1 minute');"
        }
        val process = ProcessBuilder(
            "docker", "exec", "studymind-postgres",
            "psql", "-U", "studymind", "-d", "studymind_db",
            "-v", "ON_ERROR_STOP=1",
            "-c", sqlStatements
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        assertEquals("Failed to seed isolated summary fixture in Postgres: $output", 0, exitCode)
    }

    private suspend fun uploadAndWaitReady(
        env: LiveEnv
    ): Pair<com.example.studymind_frontend.feature.document.domain.model.DocumentItem, ByteArray> {
        val suffix = UUID.randomUUID().toString().substring(0, 8)
        val email = "android.stage4.$suffix@studymind.dev"
        val password = "StudyMind@${suffix}1A"
        assertTrue(env.authRepo.register("Stage Four Tester", email, password) is AppResult.Success)
        assertTrue(env.authRepo.login(email, password) is AppResult.Success)

        val pdfBytes = buildAcademicPdfBytes(
            "Binary Search Tree Overview. A binary search tree stores keys so left subtree keys are smaller and right subtree keys are greater. Average search complexity is O(log n)."
        )
        val uploadResult = env.documentRepo.uploadPdf(
            payload = PdfUploadPayload(
                fileName = "bst-notes-$suffix.pdf",
                mimeType = "application/pdf",
                sizeBytes = pdfBytes.size.toLong(),
                title = "Binary Search Tree Notes $suffix",
                subjectId = null,
                openStream = { ByteArrayInputStream(pdfBytes) }
            ),
            onProgress = {}
        )
        assertTrue("Upload failed: $uploadResult", uploadResult is AppResult.Success)
        val doc = ((uploadResult as AppResult.Success).data as DocumentUploadOutcome.Completed).document

        var status = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
        var pollCount = 0
        while ((status.status == DocumentStatus.UPLOADED || status.status == DocumentStatus.PROCESSING) && pollCount < 30) {
            delay(1_500L)
            status = (env.documentRepo.getDocumentStatus(doc.id) as AppResult.Success).data
            pollCount++
        }
        assertEquals(
            "Document did not become READY (errorMessage=${status.errorMessage})",
            DocumentStatus.READY,
            status.status
        )
        assertTrue(status.totalChunks > 0)
        return doc to pdfBytes
    }

    private fun buildAcademicPdfBytes(text: String): ByteArray {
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

private class Stage4LiveTokenStorage : TokenStorage {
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
