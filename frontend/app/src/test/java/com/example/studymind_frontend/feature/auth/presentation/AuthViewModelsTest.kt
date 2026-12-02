package com.example.studymind_frontend.feature.auth.presentation

import androidx.lifecycle.SavedStateHandle
import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.feature.auth.domain.model.LogoutOutcome
import com.example.studymind_frontend.feature.auth.domain.model.SessionCheckResult
import com.example.studymind_frontend.feature.auth.domain.model.UserProfile
import com.example.studymind_frontend.feature.auth.domain.model.UserRole
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import com.example.studymind_frontend.feature.auth.presentation.login.LoginEvent
import com.example.studymind_frontend.feature.auth.presentation.login.LoginViewModel
import com.example.studymind_frontend.feature.auth.presentation.register.RegisterEvent
import com.example.studymind_frontend.feature.auth.presentation.register.RegisterViewModel
import com.example.studymind_frontend.feature.auth.presentation.splash.SplashEvent
import com.example.studymind_frontend.feature.auth.presentation.splash.SplashUiState
import com.example.studymind_frontend.feature.auth.presentation.splash.SplashViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelsTest {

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
    fun `SplashViewModel navigates to Main when session restored`() = runTest {
        val repo = FakeAuthRepository(
            sessionResult = SessionCheckResult.Authenticated(sampleUser)
        )
        val vm = SplashViewModel(repo)
        advanceUntilIdle()

        assertEquals(SplashEvent.NavigateToMain, vm.events.first())
    }

    @Test
    fun `SplashViewModel shows NetworkError on transient failure and retries`() = runTest {
        val repo = FakeAuthRepository(
            sessionResult = SessionCheckResult.TransientFailure("Mất kết nối")
        )
        val vm = SplashViewModel(repo)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state is SplashUiState.NetworkError)
        assertEquals("Mất kết nối", (state as SplashUiState.NetworkError).message)

        repo.sessionResult = SessionCheckResult.Unauthenticated
        vm.checkSession()
        advanceUntilIdle()

        assertEquals(SplashEvent.NavigateToLogin, vm.events.first())
    }

    @Test
    fun `LoginViewModel shows bannerError on 401 invalid credentials and navigates on success`() = runTest {
        val repo = FakeAuthRepository(
            loginResult = AppResult.Error(
                AppError.Api(
                    httpStatus = 401,
                    errorCode = ApiErrorCode.INVALID_CREDENTIALS,
                    rawCode = "AUTH_401_CREDENTIALS",
                    rawMessage = "Invalid email or password"
                )
            )
        )
        val vm = LoginViewModel(SavedStateHandle(), repo)
        vm.onEmailChange("alice@studymind.dev")
        vm.onPasswordChange("WrongPass@1")
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals("Email hoặc mật khẩu không chính xác.", vm.uiState.value.bannerError)

        repo.loginResult = AppResult.Success(AuthTokens("a", "r"))
        vm.onPasswordChange("StrongPass@123")
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(LoginEvent.NavigateToMain, vm.events.first())
    }

    @Test
    fun `RegisterViewModel binds 409 duplicate email directly under email field`() = runTest {
        val repo = FakeAuthRepository(
            registerResult = AppResult.Error(
                AppError.Api(
                    httpStatus = 409,
                    errorCode = ApiErrorCode.USER_ALREADY_EXISTS,
                    rawCode = "USER_409",
                    rawMessage = "Email is already registered"
                )
            )
        )
        val vm = RegisterViewModel(repo)
        vm.onFullNameChange("Nguyen Van A")
        vm.onEmailChange("alice@studymind.dev")
        vm.onPasswordChange("StrongPass@123")
        assertTrue(vm.uiState.value.passwordCriteria.isAllSatisfied)

        vm.onSubmit()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.emailError)
        assertNull(vm.uiState.value.bannerError)

        repo.registerResult = AppResult.Success(sampleUser)
        vm.onEmailChange("newuser@studymind.dev")
        vm.onSubmit()
        advanceUntilIdle()

        val event = vm.events.first()
        assertEquals(RegisterEvent.NavigateToLogin("alice@studymind.dev"), event)
    }

    companion object {
        private val sampleUser = UserProfile(
            id = "550e8400-e29b-41d4-a716-446655440000",
            fullName = "Nguyen Van A",
            email = "alice@studymind.dev",
            role = UserRole.USER,
            isActive = true,
            createdAt = "2026-12-01T03:00:00Z",
            updatedAt = "2026-12-01T03:00:00Z"
        )
    }
}

private class FakeAuthRepository(
    var sessionResult: SessionCheckResult = SessionCheckResult.Unauthenticated,
    var loginResult: AppResult<AuthTokens> = AppResult.Success(AuthTokens("a", "r")),
    var registerResult: AppResult<UserProfile> = AppResult.Error(AppError.Unknown())
) : AuthRepository {
    override suspend fun checkAndRestoreSession(): SessionCheckResult = sessionResult
    override suspend fun login(email: String, password: String): AppResult<AuthTokens> = loginResult
    override suspend fun register(fullName: String, email: String, password: String): AppResult<UserProfile> = registerResult
    override suspend fun getCurrentUser(): AppResult<UserProfile> = AppResult.Error(AppError.Unknown())
    override suspend fun updateProfile(fullName: String): AppResult<UserProfile> = AppResult.Error(AppError.Unknown())
    override suspend fun changePassword(currentPassword: String, newPassword: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun logout(): LogoutOutcome = LogoutOutcome(serverRevoked = true)
    override suspend fun refreshSession(): AppResult<AuthTokens> = loginResult
}
