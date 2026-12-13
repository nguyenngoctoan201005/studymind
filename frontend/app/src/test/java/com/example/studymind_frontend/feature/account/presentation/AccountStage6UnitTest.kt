package com.example.studymind_frontend.feature.account.presentation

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
import com.example.studymind_frontend.core.storage.ReminderPreferences
import com.example.studymind_frontend.core.storage.ThemeMode
import com.example.studymind_frontend.core.storage.ThemePreferences
import com.example.studymind_frontend.feature.flashcard.reminder.FlashcardReminderScheduler
import com.example.studymind_frontend.feature.auth.data.remote.AuthApi
import com.example.studymind_frontend.feature.auth.data.remote.UserApi
import com.example.studymind_frontend.feature.auth.data.repository.AuthRepositoryImpl
import com.example.studymind_frontend.feature.auth.domain.model.LogoutOutcome
import com.example.studymind_frontend.feature.auth.domain.model.SessionCheckResult
import com.example.studymind_frontend.feature.auth.domain.model.UserProfile
import com.example.studymind_frontend.feature.auth.domain.model.UserRole
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AccountStage6UnitTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `extractInitials formats multi-word, single-word, and blank names`() {
        assertEquals("NA", extractInitials("Nguyễn Minh Anh"))
        assertEquals("TO", extractInitials("Toàn"))
        assertEquals("A", extractInitials("A"))
        assertEquals("?", extractInitials("   "))
    }

    @Test
    fun `AccountViewModel allows theme change and logout even when profile load fails`() = runTest {
        val repo = FakeStage6AuthRepository(
            profileResult = AppResult.Error(AppError.Network("Offline"))
        )
        val themePrefs = FakeThemePreferences(ThemeMode.SYSTEM)
        val reminderPrefs = FakeReminderPreferences()
        val scheduler = FakeReminderScheduler()
        val vm = AccountViewModel(repo, themePrefs, reminderPrefs, scheduler)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.profileState is AccountProfileState.Error)

        // Theme selection still works and persists
        vm.onThemeModeSelected(ThemeMode.DARK)
        advanceUntilIdle()
        assertEquals(ThemeMode.DARK, vm.uiState.value.themeMode)
        assertEquals(ThemeMode.DARK, themePrefs.currentMode)

        // Daily flashcard reminder toggle schedules & cancels WorkManager
        vm.onToggleFlashcardReminder(true)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.flashcardReminderEnabled)
        assertEquals(1, scheduler.scheduleCalls)
        vm.onToggleFlashcardReminder(false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.flashcardReminderEnabled)
        assertEquals(1, scheduler.cancelCalls)

        // Logout dialog and confirmation still work
        vm.onRequestLogout()
        assertTrue(vm.uiState.value.isLogoutDialogVisible)
        vm.onConfirmLogout()
        advanceUntilIdle()
        assertEquals(1, repo.logoutCallCount)
        assertFalse(vm.uiState.value.isLogoutDialogVisible)
    }

    @Test
    fun `AccountViewModel edits profile via BS08 with validation and updates state on success`() = runTest {
        val updated = sampleProfile.copy(fullName = "Trần Hoàng Nam")
        val repo = FakeStage6AuthRepository(
            profileResult = AppResult.Success(sampleProfile),
            updateProfileResult = AppResult.Success(updated)
        )
        val vm = AccountViewModel(repo, FakeThemePreferences(), FakeReminderPreferences(), FakeReminderScheduler())
        advanceUntilIdle()

        vm.onOpenEditProfile()
        assertTrue(vm.uiState.value.editSheet.isVisible)
        assertEquals(sampleProfile.fullName, vm.uiState.value.editSheet.fullName)

        // Too short name blocked client-side
        vm.onEditFullNameChange("A")
        vm.onSubmitEditProfile()
        assertNotNull(vm.uiState.value.editSheet.fullNameError)
        assertEquals(0, repo.updateCallCount)

        // Valid name submits and closes sheet
        vm.onEditFullNameChange("  Trần Hoàng Nam  ")
        vm.onSubmitEditProfile()
        advanceUntilIdle()

        assertEquals(1, repo.updateCallCount)
        assertEquals("Trần Hoàng Nam", repo.lastUpdatedFullName)
        assertFalse(vm.uiState.value.editSheet.isVisible)
        assertEquals(AccountProfileState.Content(updated), vm.uiState.value.profileState)
        assertEquals(AccountEvent.ShowSnackbar("Đã cập nhật hồ sơ."), vm.events.first())
    }

    @Test
    fun `ChangePasswordViewModel validates locally and maps backend password error codes`() = runTest {
        val repo = FakeStage6AuthRepository()
        val vm = ChangePasswordViewModel(repo)

        // Empty submission -> client field errors
        vm.onSubmit()
        assertNotNull(vm.uiState.value.currentPasswordError)
        assertNotNull(vm.uiState.value.newPasswordError)
        assertNotNull(vm.uiState.value.confirmPasswordError)
        assertEquals(0, repo.changePasswordCallCount)

        // Same password blocked client-side
        vm.onCurrentPasswordChange("StrongPass@123")
        vm.onNewPasswordChange("StrongPass@123")
        vm.onConfirmPasswordChange("StrongPass@123")
        vm.onSubmit()
        assertNotNull(vm.uiState.value.newPasswordError)
        assertEquals(0, repo.changePasswordCallCount)

        // Mismatch confirm password blocked client-side
        vm.onNewPasswordChange("NewStrong@456")
        vm.onConfirmPasswordChange("Different@456")
        vm.onSubmit()
        assertNotNull(vm.uiState.value.confirmPasswordError)
        assertEquals(0, repo.changePasswordCallCount)

        // Backend AUTH_400_CURRENT_PASSWORD binds directly under currentPassword field
        repo.changePasswordResult = AppResult.Error(
            AppError.Api(
                httpStatus = 400,
                errorCode = ApiErrorCode.INVALID_CURRENT_PASSWORD,
                rawCode = "AUTH_400_CURRENT_PASSWORD",
                rawMessage = "Current password is incorrect"
            )
        )
        vm.onConfirmPasswordChange("NewStrong@456")
        vm.onSubmit()
        advanceUntilIdle()
        assertEquals("Mật khẩu hiện tại không đúng.", vm.uiState.value.currentPasswordError)
        assertNull(vm.uiState.value.bannerError)

        // Backend AUTH_400_PASSWORD_SAME binds directly under newPassword field
        repo.changePasswordResult = AppResult.Error(
            AppError.Api(
                httpStatus = 400,
                errorCode = ApiErrorCode.PASSWORD_REUSE_NOT_ALLOWED,
                rawCode = "AUTH_400_PASSWORD_SAME",
                rawMessage = "New password must be different"
            )
        )
        vm.onSubmit()
        advanceUntilIdle()
        assertEquals("Mật khẩu mới phải khác mật khẩu hiện tại.", vm.uiState.value.newPasswordError)

        // Success clears password inputs from state
        repo.changePasswordResult = AppResult.Success(Unit)
        vm.onSubmit()
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.currentPassword)
        assertEquals("", vm.uiState.value.newPassword)
        assertEquals("", vm.uiState.value.confirmPassword)
    }

    @Test
    fun `AuthRepositoryImpl changePassword and logout wipe tokens, PDF cache, run cleanup hooks, and handle server logout failure`() =
        runBlocking {
            val server = MockWebServer()
            server.start()
            val tempDir = Files.createTempDirectory("studymind_stage6_repo_test").toFile()
            try {
                val json = Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                    isLenient = true
                }
                val tokenStorage = InMemoryStage6TokenStorage()
                val pdfCache = DefaultPdfCacheManager(tempDir)
                val sessionManager = SessionManager(tokenStorage, pdfCache)
                val cleanupInvocations = AtomicInteger(0)
                sessionManager.registerCleanupHook { cleanupInvocations.incrementAndGet() }

                val baseUrl = server.url("/api/v1/")
                val mediaType = "application/json".toMediaType()
                val refreshRetrofit = Retrofit.Builder()
                    .baseUrl(baseUrl)
                    .client(OkHttpClient.Builder().build())
                    .addConverterFactory(json.asConverterFactory(mediaType))
                    .build()
                val refreshApi = refreshRetrofit.create(AuthRefreshApi::class.java)
                val client = OkHttpClient.Builder()
                    .addInterceptor(AuthInterceptor(tokenStorage))
                    .authenticator(TokenAuthenticator(tokenStorage, sessionManager, refreshApi, json))
                    .build()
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

                // 1. Change password 204 clears tokens, PDF cache, triggers cleanup hook and PASSWORD_CHANGED event
                tokenStorage.saveTokens(AuthTokens("access-1", "refresh-1"), userId = "user-1")
                val cachedPdf1 = pdfCache.targetPdfFile("doc-1", 1, "user-1")
                cachedPdf1.writeText("%PDF-1.4")
                assertTrue(cachedPdf1.exists())

                server.enqueue(MockResponse().setResponseCode(204))
                val events = mutableListOf<SessionEvent>()
                val collectorJob = launch(Dispatchers.Unconfined) {
                    sessionManager.sessionEvents.collect { events.add(it) }
                }

                val cpResult = repository.changePassword("OldPass@123", "NewPass@456")
                assertTrue(cpResult is AppResult.Success)
                val cpRequest = server.takeRequest()
                assertEquals("/api/v1/auth/change-password", cpRequest.path)
                assertEquals("Bearer access-1", cpRequest.getHeader("Authorization"))
                assertNull(tokenStorage.getTokens())
                assertFalse(cachedPdf1.exists())
                assertEquals(1, cleanupInvocations.get())
                assertEquals(
                    SessionEvent.Terminated(SessionTerminationReason.PASSWORD_CHANGED),
                    events.last()
                )

                // 2. Logout 204 revokes on server (no Bearer header since public endpoint) and wipes local state
                tokenStorage.saveTokens(AuthTokens("access-2", "refresh-2"), userId = "user-1")
                val cachedPdf2 = pdfCache.targetPdfFile("doc-2", 1, "user-1")
                cachedPdf2.writeText("%PDF-1.4")
                server.enqueue(MockResponse().setResponseCode(204))

                val logoutOk = repository.logout()
                assertTrue(logoutOk.serverRevoked)
                val logoutReq = server.takeRequest()
                assertEquals("/api/v1/auth/logout", logoutReq.path)
                assertNull(logoutReq.getHeader("Authorization"))
                assertTrue(logoutReq.body.readUtf8().contains("refresh-2"))
                assertNull(tokenStorage.getTokens())
                assertFalse(cachedPdf2.exists())
                assertEquals(2, cleanupInvocations.get())
                assertEquals(
                    SessionEvent.Terminated(SessionTerminationReason.USER_LOGOUT),
                    events.last()
                )

                // 3. Logout server failure (503) STILL clears local session and signals USER_LOGOUT_SERVER_UNREACHABLE
                tokenStorage.saveTokens(AuthTokens("access-3", "refresh-3"), userId = "user-1")
                val cachedPdf3 = pdfCache.targetPdfFile("doc-3", 1, "user-1")
                cachedPdf3.writeText("%PDF-1.4")
                server.enqueue(
                    MockResponse().setResponseCode(503)
                        .setBody("""{"success":false,"code":"COMMON_500","status":503}""")
                )

                val logoutFallback = repository.logout()
                assertFalse(logoutFallback.serverRevoked)
                assertNotNull(logoutFallback.serverErrorMessage)
                assertNull(tokenStorage.getTokens())
                assertFalse(cachedPdf3.exists())
                assertEquals(3, cleanupInvocations.get())
                assertEquals(
                    SessionEvent.Terminated(SessionTerminationReason.USER_LOGOUT_SERVER_UNREACHABLE),
                    events.last()
                )

                collectorJob.cancel()
            } finally {
                server.shutdown()
                tempDir.deleteRecursively()
            }
        }

    companion object {
        private val sampleProfile = UserProfile(
            id = "550e8400-e29b-41d4-a716-446655440000",
            fullName = "Nguyễn Minh Anh",
            email = "minhanh@studymind.edu.vn",
            role = UserRole.USER,
            isActive = true,
            createdAt = "2026-01-10T08:00:00Z",
            updatedAt = "2026-02-01T10:30:00Z"
        )
    }
}

private class FakeThemePreferences(
    initial: ThemeMode = ThemeMode.SYSTEM
) : ThemePreferences {
    private val state = MutableStateFlow(initial)
    val currentMode: ThemeMode get() = state.value
    override val themeMode: Flow<ThemeMode> = state
    override suspend fun setThemeMode(mode: ThemeMode) {
        state.value = mode
    }
}

private class FakeReminderPreferences(
    initial: Boolean = false
) : ReminderPreferences {
    private val state = MutableStateFlow(initial)
    override val flashcardReminderEnabled: Flow<Boolean> = state
    override suspend fun setFlashcardReminderEnabled(enabled: Boolean) {
        state.value = enabled
    }
}

private class FakeReminderScheduler : FlashcardReminderScheduler {
    var scheduleCalls = 0
    var cancelCalls = 0
    override fun scheduleDailyReminder() { scheduleCalls++ }
    override fun cancelDailyReminder() { cancelCalls++ }
}

private class FakeStage6AuthRepository(
    var profileResult: AppResult<UserProfile> = AppResult.Error(AppError.Unknown()),
    var updateProfileResult: AppResult<UserProfile> = AppResult.Error(AppError.Unknown()),
    var changePasswordResult: AppResult<Unit> = AppResult.Success(Unit),
    var logoutOutcome: LogoutOutcome = LogoutOutcome(serverRevoked = true)
) : AuthRepository {
    var updateCallCount = 0
    var lastUpdatedFullName: String? = null
    var changePasswordCallCount = 0
    var logoutCallCount = 0

    override suspend fun checkAndRestoreSession(): SessionCheckResult = SessionCheckResult.Unauthenticated
    override suspend fun login(email: String, password: String): AppResult<AuthTokens> =
        AppResult.Success(AuthTokens("a", "r"))
    override suspend fun register(fullName: String, email: String, password: String): AppResult<UserProfile> =
        profileResult
    override suspend fun getCurrentUser(): AppResult<UserProfile> = profileResult
    override suspend fun updateProfile(fullName: String): AppResult<UserProfile> {
        updateCallCount++
        lastUpdatedFullName = fullName
        return updateProfileResult
    }
    override suspend fun changePassword(currentPassword: String, newPassword: String): AppResult<Unit> {
        changePasswordCallCount++
        return changePasswordResult
    }
    override suspend fun logout(): LogoutOutcome {
        logoutCallCount++
        return logoutOutcome
    }
    override suspend fun refreshSession(): AppResult<AuthTokens> = AppResult.Success(AuthTokens("a", "r"))
}

private class InMemoryStage6TokenStorage : TokenStorage {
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
