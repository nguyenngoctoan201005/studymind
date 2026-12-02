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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * End-to-end integration test executing the real Frontend Retrofit/OkHttp/AuthRepository stack
 * against a live StudyMind Spring Boot Backend.
 *
 * Skipped automatically unless `-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/` is provided.
 */
class LiveBackendAuthIntegrationTest {

    private var tempDir: File? = null

    @Before
    fun setUp() {
        val baseUrl = System.getProperty("studymind.liveBackendUrl")
        Assume.assumeTrue("Skipping live backend test (studymind.liveBackendUrl not set)", !baseUrl.isNullOrBlank())
        tempDir = Files.createTempDirectory("studymind_live_auth_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir?.deleteRecursively()
    }

    @Test
    fun `end to end register, duplicate check, login, session restore, token refresh rotation, and expired session cleanup`() = runBlocking {
        val baseUrl = requireNotNull(System.getProperty("studymind.liveBackendUrl"))
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            isLenient = true
        }
        val mediaType = "application/json; charset=UTF-8".toMediaType()

        val tokenStorage = LiveTestTokenStorage()
        val pdfCache = DefaultPdfCacheManager(requireNotNull(tempDir))
        val sessionManager = SessionManager(tokenStorage, pdfCache)

        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()
        val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)

        val authenticator = TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json)
        val defaultClient = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStorage))
            .authenticator(authenticator)
            .build()

        val defaultRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(defaultClient)
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()

        val repository = AuthRepositoryImpl(
            authApi = defaultRetrofit.create(AuthApi::class.java),
            userApi = defaultRetrofit.create(UserApi::class.java),
            authRefreshApi = refreshApi,
            sessionManager = sessionManager,
            dispatchers = object : DispatcherProvider {
                override val main: CoroutineDispatcher = Dispatchers.Unconfined
                override val io: CoroutineDispatcher = Dispatchers.IO
                override val default: CoroutineDispatcher = Dispatchers.Default
            },
            json = json
        )

        val uniqueSuffix = UUID.randomUUID().toString().substring(0, 8)
        val email = "android.stage2.$uniqueSuffix@studymind.dev"
        val password = "StudyMind@${uniqueSuffix}1A"
        val fullName = "Android Stage Two"

        // 1. Register -> 201 Created
        val registerResult = repository.register(fullName = fullName, email = email, password = password)
        assertTrue("Register failed: $registerResult", registerResult is AppResult.Success)
        val registeredUser = (registerResult as AppResult.Success).data
        assertEquals(email, registeredUser.email)
        assertEquals(fullName, registeredUser.fullName)

        // 2. Duplicate Register -> 409 USER_409
        val dupResult = repository.register(fullName = fullName, email = email, password = password)
        assertTrue("Expected duplicate error", dupResult is AppResult.Error)
        val dupApiErr = (dupResult as AppResult.Error).error as AppError.Api
        assertEquals(ApiErrorCode.USER_ALREADY_EXISTS, dupApiErr.errorCode)

        // 3. Invalid Login -> 401 AUTH_401_CREDENTIALS
        val badLogin = repository.login(email = email, password = "WrongPassword@99")
        assertTrue("Expected invalid credentials error", badLogin is AppResult.Error)
        val badLoginErr = (badLogin as AppResult.Error).error as AppError.Api
        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, badLoginErr.errorCode)

        // 4. Valid Login -> 200 OK + GET /users/me identifies activeUserId
        val loginResult = repository.login(email = email, password = password)
        assertTrue("Login failed: $loginResult", loginResult is AppResult.Success)
        val initialTokens = (loginResult as AppResult.Success).data
        assertEquals(registeredUser.id, tokenStorage.getActiveUserId())

        // 5. Session restore with valid token -> Authenticated
        val restoreValid = repository.checkAndRestoreSession()
        assertTrue("Restore failed: $restoreValid", restoreValid is SessionCheckResult.Authenticated)
        assertEquals(email, (restoreValid as SessionCheckResult.Authenticated).user.email)

        // 6. Simulate expired/invalid accessToken with valid refreshToken ->
        //    TokenAuthenticator must transparently call POST /auth/refresh, rotate BOTH tokens, and succeed GET /users/me!
        tokenStorage.saveTokens(
            AuthTokens(
                accessToken = "invalid.expired.jwt",
                refreshToken = initialTokens.refreshToken
            )
        )
        val restoreViaRefresh = repository.checkAndRestoreSession()
        assertTrue("Restore via refresh failed: $restoreViaRefresh", restoreViaRefresh is SessionCheckResult.Authenticated)
        val rotatedTokens = requireNotNull(tokenStorage.getTokens())
        assertNotEquals("invalid.expired.jwt", rotatedTokens.accessToken)
        assertNotEquals(initialTokens.refreshToken, rotatedTokens.refreshToken)

        // 7. Simulate expired accessToken + already-revoked old refreshToken ->
        //    Refresh fails 401, session & tokens are cleared, returns Unauthenticated!
        tokenStorage.saveTokens(
            AuthTokens(
                accessToken = "invalid.expired.jwt",
                refreshToken = initialTokens.refreshToken // already revoked by rotation above!
            )
        )
        val restoreRevoked = repository.checkAndRestoreSession()
        assertEquals(SessionCheckResult.Unauthenticated, restoreRevoked)
        assertNull(tokenStorage.getTokens())
    }
}

private class LiveTestTokenStorage : TokenStorage {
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
