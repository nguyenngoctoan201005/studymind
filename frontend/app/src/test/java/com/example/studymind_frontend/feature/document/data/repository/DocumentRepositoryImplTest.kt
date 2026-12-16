package com.example.studymind_frontend.feature.document.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.core.storage.DefaultPdfCacheManager
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class DocumentRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var tempDir: File
    private lateinit var pdfCache: DefaultPdfCacheManager
    private lateinit var repository: DocumentRepositoryImpl
    private var lastSavedFileName: String? = null
    private var lastSavedMimeType: String? = null

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = true
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("studymind_doc_repo_test").toFile()
        pdfCache = DefaultPdfCacheManager(tempDir)

        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        repository = DocumentRepositoryImpl(
            documentApi = retrofit.create(DocumentApi::class.java),
            pdfCacheManager = pdfCache,
            tokenStorage = object : TokenStorage {
                override suspend fun getTokens(): AuthTokens? = null
                override suspend fun getAccessToken(): String? = null
                override suspend fun getRefreshToken(): String? = null
                override suspend fun getActiveUserId(): String = "user-test"
                override suspend fun saveTokens(tokens: AuthTokens, userId: String?) {}
                override suspend fun setActiveUserId(userId: String) {}
                override suspend fun clear() {}
            },
            pdfDeviceSaver = object : PdfDeviceSaver {
                override fun savePdfStream(
                    fileName: String,
                    inputStream: java.io.InputStream,
                    mimeType: String
                ): DownloadedPdfResult {
                    lastSavedFileName = fileName
                    lastSavedMimeType = mimeType
                    val bytes = inputStream.readBytes()
                    return DownloadedPdfResult(fileName, "test/$fileName", bytes.size.toLong())
                }
            },
            dispatchers = object : DispatcherProvider {
                override val main: CoroutineDispatcher = Dispatchers.Unconfined
                override val io: CoroutineDispatcher = Dispatchers.Unconfined
                override val default: CoroutineDispatcher = Dispatchers.Unconfined
            },
            json = json
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `two-step upload preserves uploaded document when subject assignment fails`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "POST" && request.path == "/api/v1/documents" ->
                    MockResponse().setResponseCode(201).setBody(SAMPLE_UPLOADED_DOC_JSON)
                request.method == "PATCH" && request.path == "/api/v1/documents/doc-101/subject" ->
                    MockResponse().setResponseCode(404).setBody(
                        """{"success":false,"code":"SUBJECT_404","message":"Subject not found","status":404}"""
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val bytes = "%PDF-1.4 sample content".toByteArray()
        val progressValues = mutableListOf<Float>()
        val result = repository.uploadPdf(
            payload = PdfUploadPayload(
                fileName = "lecture.pdf",
                mimeType = "application/pdf",
                sizeBytes = bytes.size.toLong(),
                title = "Bài giảng 1",
                subjectId = "deleted-subject-id",
                openStream = { ByteArrayInputStream(bytes) }
            ),
            onProgress = { progressValues.add(it) }
        )

        assertTrue(result is AppResult.Success)
        val outcome = (result as AppResult.Success).data
        assertTrue(outcome is DocumentUploadOutcome.UploadedButSubjectAssignFailed)
        val partial = outcome as DocumentUploadOutcome.UploadedButSubjectAssignFailed
        assertEquals("doc-101", partial.document.id)
        assertEquals(DocumentStatus.UPLOADED, partial.document.status)
        assertEquals("deleted-subject-id", partial.targetSubjectId)
        assertTrue(progressValues.last() == 1f)
    }

    @Test
    fun `deleteDocument evicts cached PDF files on 204`() = runBlocking {
        val cachedFile = pdfCache.targetPdfFile("doc-101", 1).apply { writeText("cached") }
        assertTrue(cachedFile.exists())

        server.enqueue(MockResponse().setResponseCode(204))
        val result = repository.deleteDocument("doc-101")

        assertTrue(result is AppResult.Success)
        assertFalse(cachedFile.exists())
    }

    @Test
    fun `downloadPdfToDevice preserves PPTX filename and MIME type from response headers`() = runBlocking {
        val pptxMime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", pptxMime)
                .addHeader(
                    "Content-Disposition",
                    """attachment; filename="fallback.pptx"; filename*=UTF-8''B%C3%A0i%20gi%E1%BA%A3ng%201.pptx"""
                )
                .setBody("PK\u0003\u0004dummy-pptx")
        )

        val result = repository.downloadPdfToDevice("doc-pptx", "fallback.pptx")

        assertTrue(result is AppResult.Success)
        assertEquals("Bài giảng 1.pptx", lastSavedFileName)
        assertEquals(pptxMime, lastSavedMimeType)
    }

    @Test
    fun `uploadPdf normalizes octet-stream MIME to application pdf for pdf files`() = runBlocking {
        var capturedMultipart = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                capturedMultipart = request.body.readUtf8()
                return MockResponse().setResponseCode(201).setBody(SAMPLE_UPLOADED_DOC_JSON)
            }
        }

        val bytes = "%PDF-1.4 sample content".toByteArray()
        val result = repository.uploadPdf(
            payload = PdfUploadPayload(
                fileName = "lecture.pdf",
                mimeType = "application/octet-stream",
                sizeBytes = bytes.size.toLong(),
                title = "Bài giảng 1",
                subjectId = null,
                openStream = { ByteArrayInputStream(bytes) }
            ),
            onProgress = {}
        )

        assertTrue(result is AppResult.Success)
        assertTrue(
            "Expected Content-Type: application/pdf in multipart body, got: $capturedMultipart",
            capturedMultipart.contains("Content-Type: application/pdf", ignoreCase = true)
        )
    }

    companion object {
        private val SAMPLE_UPLOADED_DOC_JSON = """
            {
              "success": true,
              "message": "Document uploaded successfully",
              "data": {
                "id": "doc-101",
                "title": "Bài giảng 1",
                "fileName": "lecture.pdf",
                "fileSize": 23,
                "contentType": "application/pdf",
                "totalPages": 1,
                "totalChunks": 0,
                "processingVersion": 1,
                "status": "UPLOADED",
                "subjectId": null,
                "processedAt": null,
                "createdAt": "2026-12-01T10:00:00Z",
                "updatedAt": "2026-12-01T10:00:00Z"
              }
            }
        """.trimIndent()
    }
}
