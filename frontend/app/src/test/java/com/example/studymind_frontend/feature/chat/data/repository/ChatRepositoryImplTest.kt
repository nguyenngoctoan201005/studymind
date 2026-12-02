package com.example.studymind_frontend.feature.chat.data.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.domain.model.MessageRole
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class ChatRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: ChatRepositoryImpl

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

        repository = ChatRepositoryImpl(
            chatApi = retrofit.create(ChatApi::class.java),
            chatAiApi = retrofit.create(ChatAiApi::class.java),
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
    fun `deserializes conversation, newest-first messages, deleted citation documentId null, and regenerate`() = runBlocking {
        var messagesPathSeen = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    request.method == "POST" && path == "/api/v1/conversations" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_CONVERSATION_JSON)
                    request.method == "PUT" && path == "/api/v1/conversations/conv-1/documents" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_DOCS_LIST_JSON)
                    request.method == "GET" && path.startsWith("/api/v1/conversations/conv-1/messages") -> {
                        messagesPathSeen = path
                        MockResponse().setResponseCode(200).setBody(SAMPLE_MESSAGES_PAGE_JSON)
                    }
                    request.method == "POST" && path == "/api/v1/conversations/conv-1/messages" ->
                        MockResponse().setResponseCode(201).setBody(SAMPLE_ASSISTANT_MESSAGE_JSON)
                    request.method == "POST" && path == "/api/v1/messages/msg-2/regenerate" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_ASSISTANT_MESSAGE_JSON)
                    request.method == "GET" && path == "/api/v1/messages/msg-2/sources" ->
                        MockResponse().setResponseCode(200).setBody(SAMPLE_SOURCES_JSON)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val created = (repository.createConversation(listOf("doc-1", "doc-2"), "Hội thoại 1") as AppResult.Success).data
        assertEquals("conv-1", created.id)
        assertEquals(2, created.documents.size)

        val updatedDocs = (repository.updateConversationDocuments("conv-1", listOf("doc-1")) as AppResult.Success).data
        assertEquals(1, updatedDocs.size)

        val page = (repository.getMessagesPage("conv-1", page = 0, size = 20) as AppResult.Success).data
        assertTrue("Expected sort=messageOrder,desc in path: $messagesPathSeen", messagesPathSeen.contains("sort=messageOrder%2Cdesc") || messagesPathSeen.contains("sort=messageOrder,desc"))
        assertEquals(1, page.messages.size)
        val msg = page.messages.first()
        assertEquals(MessageRole.ASSISTANT, msg.role)
        assertEquals(2, msg.sources.size)
        assertEquals("doc-1", msg.sources[0].documentId)
        assertEquals("Khớp cao", msg.sources[0].matchLevelLabel)
        assertNull(msg.sources[1].documentId)
        assertEquals("Liên quan", msg.sources[1].matchLevelLabel)

        val sent = (repository.sendMessage("conv-1", "Câu hỏi kiểm thử") as AppResult.Success).data
        assertEquals("msg-2", sent.id)

        val regenerated = (repository.regenerateMessage("msg-2") as AppResult.Success).data
        assertEquals("msg-2", regenerated.id)

        val sources = (repository.getMessageSources("msg-2") as AppResult.Success).data
        assertEquals(1, sources.size)
    }

    companion object {
        private val SAMPLE_CONVERSATION_JSON = """
            {
              "success": true,
              "message": "Conversation created successfully",
              "data": {
                "id": "conv-1",
                "title": "Hội thoại 1",
                "documentId": "doc-1",
                "documentIds": ["doc-1", "doc-2"],
                "documents": [
                  {"id":"doc-1","title":"Doc 1","fileName":"d1.pdf","status":"READY","totalPages":10,"totalChunks":12},
                  {"id":"doc-2","title":"Doc 2","fileName":"d2.pdf","status":"READY","totalPages":20,"totalChunks":25}
                ],
                "messageCount": 0,
                "createdAt": "2026-12-01T10:00:00Z",
                "updatedAt": "2026-12-01T10:00:00Z"
              }
            }
        """.trimIndent()

        private val SAMPLE_DOCS_LIST_JSON = """
            {
              "success": true,
              "message": "Updated",
              "data": [
                {"id":"doc-1","title":"Doc 1","fileName":"d1.pdf","status":"READY","totalPages":10,"totalChunks":12}
              ]
            }
        """.trimIndent()

        private val SAMPLE_ASSISTANT_MESSAGE_JSON = """
            {
              "success": true,
              "message": "Answer generated successfully",
              "data": {
                "id": "msg-2",
                "conversationId": "conv-1",
                "role": "ASSISTANT",
                "content": "Câu trả lời RAG có trích dẫn.",
                "messageOrder": 2,
                "modelName": "openai/gpt-4o-mini",
                "sources": [
                  {"id":"s1","documentId":"doc-1","documentName":"Doc 1","qdrantPointId":"qp-1","pageNumber":3,"excerpt":"Đoạn trích 1","relevanceScore":0.82,"processingVersion":1,"sourceOrder":1},
                  {"id":"s2","documentId":null,"documentName":"Doc Đã Xóa","qdrantPointId":"qp-2","pageNumber":7,"excerpt":"Đoạn trích snapshot","relevanceScore":0.42,"processingVersion":1,"sourceOrder":2}
                ],
                "createdAt": "2026-12-01T10:01:00Z"
              }
            }
        """.trimIndent()

        private val SAMPLE_MESSAGES_PAGE_JSON = """
            {
              "success": true,
              "message": "Messages retrieved",
              "data": {
                "content": [
                  {
                    "id": "msg-2",
                    "conversationId": "conv-1",
                    "role": "ASSISTANT",
                    "content": "Câu trả lời RAG có trích dẫn.",
                    "messageOrder": 2,
                    "modelName": "openai/gpt-4o-mini",
                    "sources": [
                      {"id":"s1","documentId":"doc-1","documentName":"Doc 1","qdrantPointId":"qp-1","pageNumber":3,"excerpt":"Đoạn trích 1","relevanceScore":0.82,"processingVersion":1,"sourceOrder":1},
                      {"id":"s2","documentId":null,"documentName":"Doc Đã Xóa","qdrantPointId":"qp-2","pageNumber":7,"excerpt":"Đoạn trích snapshot","relevanceScore":0.42,"processingVersion":1,"sourceOrder":2}
                    ],
                    "createdAt": "2026-12-01T10:01:00Z"
                  }
                ],
                "page": 0,
                "size": 20,
                "totalElements": 1,
                "totalPages": 1,
                "first": true,
                "last": true
              }
            }
        """.trimIndent()

        private val SAMPLE_SOURCES_JSON = """
            {
              "success": true,
              "message": "Sources retrieved",
              "data": [
                {"id":"s1","documentId":"doc-1","documentName":"Doc 1","qdrantPointId":"qp-1","pageNumber":3,"excerpt":"Đoạn trích 1","relevanceScore":0.82,"processingVersion":1,"sourceOrder":1}
              ]
            }
        """.trimIndent()
    }
}
