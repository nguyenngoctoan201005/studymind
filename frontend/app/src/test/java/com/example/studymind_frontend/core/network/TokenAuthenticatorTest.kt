package com.example.studymind_frontend.core.network

import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.core.security.SessionEvent
import com.example.studymind_frontend.core.security.SessionManager
import com.example.studymind_frontend.core.security.SessionTerminationReason
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.core.storage.DefaultPdfCacheManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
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
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class TokenAuthenticatorTest {

    private lateinit var server: MockWebServer
    private lateinit var tempCacheDir: File
    private lateinit var tokenStorage: InMemoryTokenStorage
    private lateinit var pdfCacheManager: DefaultPdfCacheManager
    private lateinit var sessionManager: SessionManager
    private lateinit var json: Json

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempCacheDir = Files.createTempDirectory("studymind_auth_test").toFile()
        tokenStorage = InMemoryTokenStorage()
        pdfCacheManager = DefaultPdfCacheManager(tempCacheDir)
        sessionManager = SessionManager(tokenStorage, pdfCacheManager)
        json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempCacheDir.deleteRecursively()
    }

    private fun buildClient(): OkHttpClient {
        val baseUrl = server.url("/api/v1/")
        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)

        val authInterceptor = AuthInterceptor(tokenStorage)
        val authenticator = TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json)

        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .authenticator(authenticator)
            .build()
    }

    @Test
    fun `concurrent 401 responses trigger only one refresh call and rotate both tokens`() = runBlocking {
        tokenStorage.saveTokens(AuthTokens(accessToken = "old-access", refreshToken = "old-refresh"))
        val refreshCalls = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/api/v1/auth/refresh" -> {
                        refreshCalls.incrementAndGet()
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(
                                """
                                {
                                  "success": true,
                                  "message": "Token refreshed successfully",
                                  "data": {
                                    "accessToken": "new-access",
                                    "refreshToken": "new-refresh",
                                    "tokenType": "Bearer",
                                    "expiresIn": 900
                                  }
                                }
                                """.trimIndent()
                            )
                    }
                    "/api/v1/users/me" -> {
                        if (request.getHeader("Authorization") == "Bearer new-access") {
                            MockResponse().setResponseCode(200).setBody("""{"success":true}""")
                        } else {
                            MockResponse().setResponseCode(401).setBody("""{"success":false,"code":"AUTH_401_TOKEN_EXPIRED"}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = buildClient()
        val results = (1..3).map {
            async(Dispatchers.IO) {
                client.newCall(Request.Builder().url(server.url("/api/v1/users/me")).build())
                    .execute()
                    .use { it.code }
            }
        }.awaitAll()

        assertTrue(results.all { it == 200 })
        assertEquals(1, refreshCalls.get())
        assertEquals("new-access", tokenStorage.getAccessToken())
        assertEquals("new-refresh", tokenStorage.getRefreshToken())
    }

    @Test
    fun `refresh 401 clears tokens, clears pdf cache, and terminates session without looping`() = runBlocking {
        tokenStorage.saveTokens(AuthTokens(accessToken = "expired-access", refreshToken = "revoked-refresh"))
        val cachedPdf = pdfCacheManager.targetPdfFile("doc-1", 1).apply { writeText("pdf-bytes") }
        assertTrue(cachedPdf.exists())

        val refreshCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/api/v1/auth/refresh" -> {
                        refreshCalls.incrementAndGet()
                        MockResponse()
                            .setResponseCode(401)
                            .setBody("""{"success":false,"code":"AUTH_401_TOKEN_INVALID","status":401}""")
                    }
                    "/api/v1/documents" -> MockResponse().setResponseCode(401)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val eventDeferred = async { sessionManager.sessionEvents.first() }
        val client = buildClient()
        val responseCode = client.newCall(Request.Builder().url(server.url("/api/v1/documents")).build())
            .execute()
            .use { it.code }

        assertEquals(401, responseCode)
        assertEquals(1, refreshCalls.get())
        assertNull(tokenStorage.getTokens())
        assertTrue(!cachedPdf.exists())
        val event = eventDeferred.await()
        assertEquals(SessionEvent.Terminated(SessionTerminationReason.TOKEN_EXPIRED), event)
    }

    @Test
    fun `public login 401 never triggers refresh`() = runBlocking {
        tokenStorage.saveTokens(AuthTokens(accessToken = "some-access", refreshToken = "some-refresh"))
        val refreshCalls = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/api/v1/auth/refresh" -> {
                        refreshCalls.incrementAndGet()
                        MockResponse().setResponseCode(200)
                    }
                    "/api/v1/auth/login" -> MockResponse().setResponseCode(401)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = buildClient()
        val code = client.newCall(Request.Builder().url(server.url("/api/v1/auth/login")).build())
            .execute()
            .use { it.code }

        assertEquals(401, code)
        assertEquals(0, refreshCalls.get())
    }
}

private class InMemoryTokenStorage : TokenStorage {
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
