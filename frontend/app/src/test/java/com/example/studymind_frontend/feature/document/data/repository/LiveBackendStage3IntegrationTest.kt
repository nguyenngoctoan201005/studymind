package com.example.studymind_frontend.feature.document.data.repository

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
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
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.model.DocumentStatus
import com.example.studymind_frontend.feature.document.domain.model.DocumentUploadOutcome
import com.example.studymind_frontend.feature.document.domain.model.DownloadedPdfResult
import com.example.studymind_frontend.feature.document.domain.model.PdfUploadPayload
import com.example.studymind_frontend.feature.subject.data.remote.SubjectApi
import com.example.studymind_frontend.feature.subject.data.repository.SubjectRepositoryImpl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * End-to-end integration test executing Stage 3 flows (Subject CRUD, PDF upload + subject assign,
 * status polling, search/filter/sort, rename, uncategorize via subject delete, and document delete)
 * against a live StudyMind Backend using an isolated ephemeral user account.
 *
 * Skipped automatically unless `-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/` is set.
 * Never calls LLM endpoints.
 */
class LiveBackendStage3IntegrationTest {

    private var tempDir: File? = null

    @Before
    fun setUp() {
        val baseUrl = System.getProperty("studymind.liveBackendUrl")
        Assume.assumeTrue("Skipping live backend Stage 3 test", !baseUrl.isNullOrBlank())
        tempDir = Files.createTempDirectory("studymind_live_stage3_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir?.deleteRecursively()
    }

    @Test
    fun `end to end subject CRUD, PDF upload, status polling, search, filter, rename, and delete`() = runBlocking {
        val baseUrl = requireNotNull(System.getProperty("studymind.liveBackendUrl"))
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            isLenient = true
        }
        val mediaType = "application/json; charset=UTF-8".toMediaType()
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = Dispatchers.Unconfined
            override val io: CoroutineDispatcher = Dispatchers.IO
            override val default: CoroutineDispatcher = Dispatchers.Default
        }

        val tokenStorage = Stage3LiveTokenStorage()
        val pdfCache = DefaultPdfCacheManager(requireNotNull(tempDir))
        val sessionManager = SessionManager(tokenStorage, pdfCache)

        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()
        val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)

        val defaultClient = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStorage))
            .authenticator(TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json))
            .build()
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(defaultClient)
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()

        val authRepo = AuthRepositoryImpl(
            authApi = retrofit.create(AuthApi::class.java),
            userApi = retrofit.create(UserApi::class.java),
            authRefreshApi = refreshApi,
            sessionManager = sessionManager,
            dispatchers = dispatchers,
            json = json
        )
        val subjectApi = retrofit.create(SubjectApi::class.java)
        val documentApi = retrofit.create(DocumentApi::class.java)
        val subjectRepo = SubjectRepositoryImpl(subjectApi, dispatchers, json)
        val documentRepo = DocumentRepositoryImpl(
            documentApi = documentApi,
            pdfCacheManager = pdfCache,
            tokenStorage = tokenStorage,
            pdfDeviceSaver = object : PdfDeviceSaver {
                override fun savePdfStream(
                    fileName: String,
                    inputStream: java.io.InputStream,
                    mimeType: String
                ): DownloadedPdfResult {
                    val bytes = inputStream.readBytes()
                    return DownloadedPdfResult(fileName, "test/$fileName", bytes.size.toLong())
                }
            },
            dispatchers = dispatchers,
            json = json
        )

        // 0. Register + Login isolated user
        val suffix = UUID.randomUUID().toString().substring(0, 8)
        val email = "android.stage3.$suffix@studymind.dev"
        val password = "StudyMind@${suffix}1A"
        assertTrue(authRepo.register("Stage Three Tester", email, password) is AppResult.Success)
        assertTrue(authRepo.login(email, password) is AppResult.Success)

        // 1. Create Subject + verify 409 duplicate + PATCH update & clear description
        val createdSubject = (subjectRepo.createSubject("Giai tich $suffix", "Mo ta ban dau") as AppResult.Success).data
        assertEquals("Mo ta ban dau", createdSubject.description)
        assertEquals(0L, createdSubject.documentCount)

        val duplicateSubject = subjectRepo.createSubject("giai tich $suffix", null)
        assertTrue(duplicateSubject is AppResult.Error)
        assertEquals(
            ApiErrorCode.SUBJECT_ALREADY_EXISTS,
            ((duplicateSubject as AppResult.Error).error as AppError.Api).errorCode
        )

        val updatedSubject = (subjectRepo.updateSubject(createdSubject.id, "Giai tich 1 $suffix", "") as AppResult.Success).data
        assertEquals("Giai tich 1 $suffix", updatedSubject.name)
        assertNull("Sending empty string on PATCH must clear description", updatedSubject.description)

        // 2. Upload real minimal PDF with selectable text + 2-step subject assignment
        val pdfBytes = buildMinimalValidPdfBytes("StudyMind Stage 3 Integration Test Document $suffix")
        val progressEvents = mutableListOf<Float>()
        val uploadResult = documentRepo.uploadPdf(
            payload = PdfUploadPayload(
                fileName = "giai-tich-$suffix.pdf",
                mimeType = "application/pdf",
                sizeBytes = pdfBytes.size.toLong(),
                title = "Giao trinh Giai tich $suffix",
                subjectId = createdSubject.id,
                openStream = { ByteArrayInputStream(pdfBytes) }
            ),
            onProgress = { progressEvents.add(it) }
        )
        assertTrue("Upload failed: $uploadResult", uploadResult is AppResult.Success)
        val completed = (uploadResult as AppResult.Success).data as DocumentUploadOutcome.Completed
        val uploadedDoc = completed.document
        assertEquals(createdSubject.id, uploadedDoc.subjectId)
        assertTrue(progressEvents.isNotEmpty() && progressEvents.last() == 1f)

        // 3. Poll GET /documents/{id}/status until document exits PROCESSING (READY or FAILED)
        var latestStatus = (documentRepo.getDocumentStatus(uploadedDoc.id) as AppResult.Success).data
        var attempts = 0
        while ((latestStatus.status == DocumentStatus.UPLOADED || latestStatus.status == DocumentStatus.PROCESSING) && attempts < 20) {
            delay(1_000L)
            latestStatus = (documentRepo.getDocumentStatus(uploadedDoc.id) as AppResult.Success).data
            attempts++
        }
        assertNotNull(latestStatus.status)
        assertTrue(
            "Expected terminal status after polling, got ${latestStatus.status}",
            latestStatus.status == DocumentStatus.READY || latestStatus.status == DocumentStatus.FAILED
        )

        // 4. Verify search + subject filter + documentCount = 1
        val filteredResp = documentApi.listDocuments(
            keyword = suffix,
            subjectId = createdSubject.id,
            uncategorized = false,
            sort = "title,asc"
        )
        assertTrue(filteredResp.isSuccessful)
        assertEquals(1, filteredResp.body()?.data?.content?.size)

        val subjectDetail = (subjectRepo.getSubjectDetail(createdSubject.id) as AppResult.Success).data
        assertEquals(1L, subjectDetail.documentCount)

        // 5. Rename document (PATCH /documents/{id})
        val renamed = (documentRepo.renameDocument(uploadedDoc.id, "Giao trinh Da Doi Ten $suffix") as AppResult.Success).data
        assertEquals("Giao trinh Da Doi Ten $suffix", renamed.title)

        // 6. Delete subject -> document must remain intact and move to uncategorized (subjectId == null)
        assertTrue(subjectRepo.deleteSubject(createdSubject.id) is AppResult.Success)
        val afterSubjectDelete = (documentRepo.getDocumentDetail(uploadedDoc.id) as AppResult.Success).data
        assertNull(afterSubjectDelete.subjectId)

        val uncategorizedResp = documentApi.listDocuments(
            keyword = suffix,
            subjectId = null,
            uncategorized = true
        )
        assertTrue(uncategorizedResp.isSuccessful)
        assertEquals(1, uncategorizedResp.body()?.data?.content?.size)

        // 7. Cleanup: Delete test document (204 No Content)
        val deleteResult = documentRepo.deleteDocument(uploadedDoc.id)
        assertTrue("Delete document failed: $deleteResult", deleteResult is AppResult.Success)
    }

    /**
     * Generates a structurally valid single-page PDF 1.4 containing extractable text
     * so Backend PDFBox validation and extraction accept it as a real PDF.
     */
    private fun buildMinimalValidPdfBytes(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()

        fun writeStr(s: String) {
            out.write(s.toByteArray(Charsets.US_ASCII))
        }

        val escapedText = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        val contentStream = "BT /F1 12 Tf 72 720 Td ($escapedText) Tj ET\n"

        writeStr("%PDF-1.4\n")

        offsets += out.size()
        writeStr("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        offsets += out.size()
        writeStr("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")

        offsets += out.size()
        writeStr("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n")

        offsets += out.size()
        writeStr("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")

        offsets += out.size()
        writeStr("5 0 obj\n<< /Length ${contentStream.length} >>\nstream\n${contentStream}endstream\nendobj\n")

        val xrefOffset = out.size()
        writeStr("xref\n0 ${offsets.size + 1}\n")
        writeStr("0000000000 65535 f \n")
        for (offset in offsets) {
            writeStr(String.format("%010d 00000 n \n", offset))
        }
        writeStr("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }
}

private class Stage3LiveTokenStorage : TokenStorage {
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

    override suspend fun setActiveUserId(userId: String) {
        this.userId = userId
    }

    override suspend fun clear() {
        tokens = null
        userId = null
    }
}
