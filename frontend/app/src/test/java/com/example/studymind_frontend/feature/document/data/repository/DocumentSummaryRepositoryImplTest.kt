package com.example.studymind_frontend.feature.document.data.repository

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryAiApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryApi
import com.example.studymind_frontend.feature.document.domain.model.SummaryType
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

class DocumentSummaryRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: DocumentSummaryRepositoryImpl

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        repository = DocumentSummaryRepositoryImpl(
            summaryApi = retrofit.create(DocumentSummaryApi::class.java),
            summaryAiApi = retrofit.create(DocumentSummaryAiApi::class.java),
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
    }

    @Test
    fun `parses POST 201, GET 200, and DELETE 204 summary contracts accurately`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "POST" && request.path == "/api/v1/documents/doc-1/summary" ->
                    MockResponse().setResponseCode(201).setBody(SAMPLE_SUMMARY_JSON)
                request.method == "GET" && request.path == "/api/v1/documents/doc-1/summary?summaryType=SHORT" ->
                    MockResponse().setResponseCode(200).setBody(SAMPLE_SUMMARY_JSON)
                request.method == "DELETE" && request.path == "/api/v1/documents/doc-1/summary?summaryType=SHORT" ->
                    MockResponse().setResponseCode(204)
                request.method == "DELETE" && request.path == "/api/v1/documents/doc-1/summary" ->
                    MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
                    .setBody("""{"success":false,"code":"DOC_404_SUMMARY","status":404}""")
            }
        }

        val created = repository.generateSummary("doc-1", SummaryType.SHORT, regenerate = false)
        assertTrue(created is AppResult.Success)
        val summary = (created as AppResult.Success).data
        assertEquals(SummaryType.SHORT, summary.summaryType)
        assertFalse(summary.stale)
        assertEquals("openai/gpt-4o-mini", summary.modelName)

        val loaded = repository.getSummary("doc-1", SummaryType.SHORT)
        assertTrue(loaded is AppResult.Success)
        assertEquals(summary.content, (loaded as AppResult.Success).data.content)

        assertTrue(repository.deleteSummary("doc-1", SummaryType.SHORT) is AppResult.Success)
        assertTrue(repository.deleteSummary("doc-1", null) is AppResult.Success)

        val missing = repository.getSummary("doc-1", SummaryType.KEY_POINTS)
        assertTrue(missing is AppResult.Error)
        assertEquals(
            ApiErrorCode.DOCUMENT_SUMMARY_NOT_FOUND,
            ((missing as AppResult.Error).error as AppError.Api).errorCode
        )
    }

    companion object {
        private val SAMPLE_SUMMARY_JSON = """
            {
              "success": true,
              "message": "Document summary generated successfully",
              "data": {
                "id": "sum-1",
                "documentId": "doc-1",
                "summaryType": "SHORT",
                "content": "## Tóm tắt\n- Ý chính 1",
                "modelName": "openai/gpt-4o-mini",
                "processingVersion": 1,
                "stale": false,
                "createdAt": "2026-12-01T09:00:00Z",
                "updatedAt": "2026-12-01T09:00:00Z"
              }
            }
        """.trimIndent()
    }
}
