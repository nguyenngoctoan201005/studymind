package com.example.studymind_frontend.feature.auth.data.repository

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
import com.example.studymind_frontend.feature.auth.domain.model.SessionCheckResult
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.nio.file.Files

class AuthRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var tempDir: File
    private lateinit var tokenStorage: FakeTokenStorage
    private lateinit var pdfCacheManager: DefaultPdfCacheManager
    private lateinit var sessionManager: SessionManager
    private lateinit var repository: AuthRepositoryImpl

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = true
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("studymind_auth_repo_test").toFile()
        tokenStorage = FakeTokenStorage()
        pdfCacheManager = DefaultPdfCacheManager(tempDir)
        sessionManager = SessionManager(tokenStorage, pdfCacheManager)

        val baseUrl = server.url("/api/v1/")
        val mediaType = "application/json".toMediaType()

        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()
        val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)

        val authenticator = TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json)
        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStorage))
            .authenticator(authenticator)
            .build()

        val defaultRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()

        repository = AuthRepositoryImpl(
            authApi = defaultRetrofit.create(AuthApi::class.java),
            userApi = defaultRetrofit.create(UserApi::class.java),
            authRefreshApi = refreshApi,
            sessionManager = sessionManager,
            dispatchers = TestDispatchers,
            json = json
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `checkAndRestoreSession returns Unauthenticated without network call when no tokens exist`() = runBlocking {
        val result = repository.checkAndRestoreSession()
        assertEquals(SessionCheckResult.Unauthenticated, result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `checkAndRestoreSession refreshes expired access token transparently and restores session`() = runBlocking {
        tokenStorage.saveTokens(AuthTokens("expired-access", "valid-refresh"))

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/users/me" -> {
                    if (request.getHeader("Authorization") == "Bearer fresh-access") {
                        MockResponse().setResponseCode(200).setBody(SAMPLE_USER_JSON)
                    } else {
                        MockResponse().setResponseCode(401)
                            .setBody("""{"success":false,"code":"AUTH_401_TOKEN_EXPIRED","status":401}""")
                    }
                }
                "/api/v1/auth/refresh" -> MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "success": true,
                      "message": "Token refreshed successfully",
                      "data": {
                        "accessToken": "fresh-access",
                        "refreshToken": "fresh-refresh",
                        "tokenType": "Bearer",
                        "expiresIn": 900
                      }
                    }
                    """.trimIndent()
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val result = repository.checkAndRestoreSession()

        assertTrue(result is SessionCheckResult.Authenticated)
        assertEquals("alice@studymind.dev", (result as SessionCheckResult.Authenticated).user.email)
        assertEquals("fresh-access", tokenStorage.getAccessToken())
        assertEquals("fresh-refresh", tokenStorage.getRefreshToken())
        assertEquals("550e8400-e29b-41d4-a716-446655440000", tokenStorage.getActiveUserId())
    }

    @Test
    fun `checkAndRestoreSession preserves tokens on 503 transient failure`() = runBlocking {
        tokenStorage.saveTokens(AuthTokens("valid-access", "valid-refresh"))
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"success":false,"code":"COMMON_500","status":503}"""))

        val result = repository.checkAndRestoreSession()

        assertTrue(result is SessionCheckResult.TransientFailure)
        assertEquals("valid-access", tokenStorage.getAccessToken())
    }

    @Test
    fun `login stores tokens and purges previous user pdf cache on account switch`() = runBlocking {
        tokenStorage.saveTokens(AuthTokens("old-u1", "old-r1"), userId = "previous-user-id")
        val oldCachedPdf = pdfCacheManager.targetPdfFile("doc-old", 1).apply { writeText("old-pdf") }
        assertTrue(oldCachedPdf.exists())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/login" -> MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "success": true,
                      "message": "Login successful",
                      "data": {
                        "accessToken": "new-u2-access",
                        "refreshToken": "new-u2-refresh",
                        "tokenType": "Bearer",
                        "expiresIn": 900
                      }
                    }
                    """.trimIndent()
                )
                "/api/v1/users/me" -> MockResponse().setResponseCode(200).setBody(SAMPLE_USER_JSON)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val result = repository.login("alice@studymind.dev", "StrongPass@123")

        assertTrue(result is AppResult.Success)
        assertEquals("new-u2-access", tokenStorage.getAccessToken())
        assertEquals("550e8400-e29b-41d4-a716-446655440000", tokenStorage.getActiveUserId())
        assertFalse(oldCachedPdf.exists())
    }

    @Test
    fun `register maps 409 conflict to USER_ALREADY_EXISTS`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(409).setBody(
                """{"success":false,"code":"USER_409","message":"Email is already registered","status":409}"""
            )
        )

        val result = repository.register("Nguyen Van A", "alice@studymind.dev", "StrongPass@123")

        assertTrue(result is AppResult.Error)
        val error = (result as AppResult.Error).error as AppError.Api
        assertEquals(ApiErrorCode.USER_ALREADY_EXISTS, error.errorCode)
        assertNull(tokenStorage.getTokens())
    }

    companion object {
        private val SAMPLE_USER_JSON = """
            {
              "success": true,
              "message": "Profile retrieved successfully",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440000",
                "fullName": "Nguyen Van A",
                "email": "alice@studymind.dev",
                "role": "USER",
                "isActive": true,
                "createdAt": "2026-12-01T03:00:00Z",
                "updatedAt": "2026-12-01T03:00:00Z"
              }
            }
        """.trimIndent()
    }
}

private object TestDispatchers : DispatcherProvider {
    override val main: CoroutineDispatcher = Dispatchers.Unconfined
    override val io: CoroutineDispatcher = Dispatchers.Unconfined
    override val default: CoroutineDispatcher = Dispatchers.Unconfined
}

private class FakeTokenStorage : TokenStorage {
    private var tokens: AuthTokens? = null
    private var activeUserId: String? = null

    override suspend fun getTokens(): AuthTokens? = tokens
    override suspend fun getAccessToken(): String? = tokens?.accessToken
    override suspend fun getRefreshToken(): String? = tokens?.refreshToken
    override suspend fun getActiveUserId(): String? = activeUserId

    override suspend fun saveTokens(tokens: AuthTokens, userId: String?) {
        this.tokens = tokens
        if (userId != null) this.activeUserId = userId
    }

    override suspend fun setActiveUserId(userId: String) {
        this.activeUserId = userId
    }

    override suspend fun clear() {
        tokens = null
        activeUserId = null
    }
}
