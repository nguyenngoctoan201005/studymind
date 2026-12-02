package com.example.studymind_frontend.feature.account.data.repository

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.network.AuthInterceptor
import com.example.studymind_frontend.core.network.AuthRefreshApi
import com.example.studymind_frontend.core.network.TokenAuthenticator
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.core.security.SessionEvent
import com.example.studymind_frontend.core.security.SessionManager
import com.example.studymind_frontend.core.security.SessionTerminationReason
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.core.storage.DefaultPdfCacheManager
import com.example.studymind_frontend.feature.auth.data.remote.AuthApi
import com.example.studymind_frontend.feature.auth.data.remote.UserApi
import com.example.studymind_frontend.feature.auth.data.repository.AuthRepositoryImpl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Live Backend Stage 6 integration test verifying:
 * - GET /api/v1/users/me
 * - PATCH /api/v1/users/me (success + validation error)
 * - POST /api/v1/auth/logout (single-device refresh token revocation + local cache/token cleanup)
 * - POST /api/v1/auth/change-password (wrong password, password reuse, 204 revokes ALL device tokens)
 *
 * Skipped automatically unless `-Dstudymind.liveBackendUrl=http://127.0.0.1:8080/api/v1/` is provided.
 */
class LiveBackendStage6IntegrationTest {

    private var tempDirA: File? = null
    private var tempDirB: File? = null

    @Before
    fun setUp() {
        val baseUrl = System.getProperty("studymind.liveBackendUrl")
        Assume.assumeTrue("Skipping live backend test (studymind.liveBackendUrl not set)", !baseUrl.isNullOrBlank())
        tempDirA = Files.createTempDirectory("studymind_live_stage6_a").toFile()
        tempDirB = Files.createTempDirectory("studymind_live_stage6_b").toFile()
    }

    @After
    fun tearDown() {
        tempDirA?.deleteRecursively()
        tempDirB?.deleteRecursively()
    }

    @Test
    fun `live backend profile get and update, single-device logout, and change-password global revocation`(): Unit =
        runBlocking {
            val baseUrl = requireNotNull(System.getProperty("studymind.liveBackendUrl"))
            val deviceA = buildClientStack(baseUrl, requireNotNull(tempDirA))
            val deviceB = buildClientStack(baseUrl, requireNotNull(tempDirB))

            val eventsA = mutableListOf<SessionEvent>()
            val collectorJob = launch(Dispatchers.Unconfined) {
                deviceA.sessionManager.sessionEvents.collect { eventsA.add(it) }
            }

            try {
                val suffix = UUID.randomUUID().toString().substring(0, 8)
                val email = "android.stage6.$suffix@studymind.dev"
                val initialPassword = "StudyMind@${suffix}1A"
                val updatedPassword = "StudyMind@${suffix}9Z"

                // 1. Register user & login on both Device A and Device B
                val reg = deviceA.repository.register("Stage Six User", email, initialPassword)
                assertTrue("Register failed: $reg", reg is AppResult.Success)
                val userId = (reg as AppResult.Success).data.id

                val loginA1 = deviceA.repository.login(email, initialPassword)
                assertTrue("Login A failed: $loginA1", loginA1 is AppResult.Success)
                val tokensA1 = (loginA1 as AppResult.Success).data

                val loginB1 = deviceB.repository.login(email, initialPassword)
                assertTrue("Login B failed: $loginB1", loginB1 is AppResult.Success)

                // 2. GET /users/me returns accurate profile
                val fetched = deviceA.repository.getCurrentUser()
                assertTrue("GET /users/me failed: $fetched", fetched is AppResult.Success)
                assertEquals("Stage Six User", (fetched as AppResult.Success).data.fullName)
                assertEquals(email, fetched.data.email)

                // 3. PATCH /users/me validation failure on 1-char fullName -> 400 COMMON_400_VALIDATION
                val invalidPatch = deviceA.repository.updateProfile("X")
                assertTrue("Expected validation failure", invalidPatch is AppResult.Error)
                val invalidErr = (invalidPatch as AppResult.Error).error as AppError.Api
                assertEquals(ApiErrorCode.VALIDATION_ERROR, invalidErr.errorCode)
                assertTrue(invalidErr.fieldErrors.containsKey("fullName"))

                // 4. PATCH /users/me success updates fullName and persists
                val validPatch = deviceA.repository.updateProfile("  Nguyễn Văn Stage6  ")
                assertTrue("PATCH /users/me failed: $validPatch", validPatch is AppResult.Success)
                assertEquals("Nguyễn Văn Stage6", (validPatch as AppResult.Success).data.fullName)

                val refetched = deviceA.repository.getCurrentUser()
                assertEquals("Nguyễn Văn Stage6", (refetched as AppResult.Success).data.fullName)

                // 5. Logout Device A -> 204 revokes ONLY Device A token, clears local tokens + PDF cache
                val cachedPdfA = deviceA.pdfCache.targetPdfFile("doc-stage6", 1, userId)
                cachedPdfA.writeText("%PDF-1.4")
                assertTrue(cachedPdfA.exists())

                val logoutOutcome = deviceA.repository.logout()
                assertTrue("Expected server revocation on logout", logoutOutcome.serverRevoked)
                assertNull(deviceA.tokenStorage.getTokens())
                assertFalse("PDF cache must be wiped on logout", cachedPdfA.exists())
                assertEquals(1, deviceA.cleanupCalls.get())
                assertEquals(
                    SessionEvent.Terminated(SessionTerminationReason.USER_LOGOUT),
                    eventsA.last()
                )

                // Verify Device A's old refresh token is revoked on server (401 AUTH_401_TOKEN_INVALID)
                deviceA.tokenStorage.saveTokens(tokensA1, userId)
                val refreshA = deviceA.repository.refreshSession()
                assertTrue("Revoked Device A refresh token must fail", refreshA is AppResult.Error)
                assertEquals(
                    ApiErrorCode.TOKEN_INVALID,
                    ((refreshA as AppResult.Error).error as AppError.Api).errorCode
                )

                // Verify Device B's session is STILL valid (single-device logout isolation)
                val refreshB = deviceB.repository.refreshSession()
                assertTrue("Device B refresh must still succeed after Device A logout: $refreshB", refreshB is AppResult.Success)

                // 6. Re-login Device A, test change-password validation & error codes
                val loginA2 = deviceA.repository.login(email, initialPassword)
                assertTrue("Re-login A failed: $loginA2", loginA2 is AppResult.Success)
                val tokensA2 = (loginA2 as AppResult.Success).data

                // 6a. Wrong current password -> 400 AUTH_400_CURRENT_PASSWORD
                val wrongCurrent = deviceA.repository.changePassword("WrongPass@999", updatedPassword)
                assertTrue("Expected INVALID_CURRENT_PASSWORD", wrongCurrent is AppResult.Error)
                assertEquals(
                    ApiErrorCode.INVALID_CURRENT_PASSWORD,
                    ((wrongCurrent as AppResult.Error).error as AppError.Api).errorCode
                )

                // 6b. Same password -> 400 AUTH_400_PASSWORD_SAME
                val samePassword = deviceA.repository.changePassword(initialPassword, initialPassword)
                assertTrue("Expected PASSWORD_REUSE_NOT_ALLOWED", samePassword is AppResult.Error)
                assertEquals(
                    ApiErrorCode.PASSWORD_REUSE_NOT_ALLOWED,
                    ((samePassword as AppResult.Error).error as AppError.Api).errorCode
                )

                // 7. Valid change-password -> 204 wipes local session/cache AND revokes ALL device tokens (A & B)
                val cachedPdfA2 = deviceA.pdfCache.targetPdfFile("doc-stage6-2", 1, userId)
                cachedPdfA2.writeText("%PDF-1.4")

                val changed = deviceA.repository.changePassword(initialPassword, updatedPassword)
                assertTrue("Change password failed: $changed", changed is AppResult.Success)
                assertNull(deviceA.tokenStorage.getTokens())
                assertFalse("PDF cache must be wiped on password change", cachedPdfA2.exists())
                assertEquals(
                    SessionEvent.Terminated(SessionTerminationReason.PASSWORD_CHANGED),
                    eventsA.last()
                )

                // Verify Device A's refresh token is revoked
                deviceA.tokenStorage.saveTokens(tokensA2, userId)
                val refreshAAfterChange = deviceA.repository.refreshSession()
                assertTrue("Device A token must be revoked after password change", refreshAAfterChange is AppResult.Error)

                // Verify Device B's refresh token is ALSO revoked (global revocation across all devices)
                val refreshBAfterChange = deviceB.repository.refreshSession()
                assertTrue("Device B token must be revoked after password change", refreshBAfterChange is AppResult.Error)
                assertEquals(
                    ApiErrorCode.TOKEN_INVALID,
                    ((refreshBAfterChange as AppResult.Error).error as AppError.Api).errorCode
                )

                // Verify old password fails login and new password succeeds login
                val oldPwLogin = deviceA.repository.login(email, initialPassword)
                assertTrue("Old password login must fail", oldPwLogin is AppResult.Error)
                assertEquals(
                    ApiErrorCode.INVALID_CREDENTIALS,
                    ((oldPwLogin as AppResult.Error).error as AppError.Api).errorCode
                )

                val newPwLogin = deviceA.repository.login(email, updatedPassword)
                assertTrue("New password login must succeed: $newPwLogin", newPwLogin is AppResult.Success)

                // Clean logout of test session
                deviceA.repository.logout()
                Unit
            } finally {
                collectorJob.cancel()
            }
        }

    private fun buildClientStack(baseUrl: String, cacheDir: File): ClientStack {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            isLenient = true
        }
        val mediaType = "application/json; charset=UTF-8".toMediaType()
        val tokenStorage = LiveStage6TokenStorage()
        val pdfCache = DefaultPdfCacheManager(cacheDir)
        val sessionManager = SessionManager(tokenStorage, pdfCache)
        val cleanupCalls = AtomicInteger(0)

        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()
        val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)

        val authenticator = TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json)
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStorage))
            .authenticator(authenticator)
            .build()
        sessionManager.registerCleanupHook {
            cleanupCalls.incrementAndGet()
            client.dispatcher.cancelAll()
        }

        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(mediaType))
            .build()

        val repository = AuthRepositoryImpl(
            authApi = retrofit.create(AuthApi::class.java),
            userApi = retrofit.create(UserApi::class.java),
            authRefreshApi = refreshApi,
            sessionManager = sessionManager,
            dispatchers = object : DispatcherProvider {
                override val main: CoroutineDispatcher = Dispatchers.Unconfined
                override val io: CoroutineDispatcher = Dispatchers.IO
                override val default: CoroutineDispatcher = Dispatchers.Default
            },
            json = json
        )

        return ClientStack(tokenStorage, pdfCache, sessionManager, cleanupCalls, repository)
    }

    private data class ClientStack(
        val tokenStorage: LiveStage6TokenStorage,
        val pdfCache: DefaultPdfCacheManager,
        val sessionManager: SessionManager,
        val cleanupCalls: AtomicInteger,
        val repository: AuthRepositoryImpl
    )
}

private class LiveStage6TokenStorage : TokenStorage {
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
