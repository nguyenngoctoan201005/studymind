package com.example.studymind_frontend.feature.auth.data.repository

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.common.AppError
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.DispatcherProvider
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.core.common.map
import com.example.studymind_frontend.core.common.parseErrorResponse
import com.example.studymind_frontend.core.common.safeApiCall
import com.example.studymind_frontend.core.common.safeEmptyApiCall
import com.example.studymind_frontend.core.network.AuthRefreshApi
import com.example.studymind_frontend.core.network.RefreshTokenRequestDto
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.core.security.SessionManager
import com.example.studymind_frontend.core.security.SessionTerminationReason
import com.example.studymind_frontend.feature.auth.data.remote.AuthApi
import com.example.studymind_frontend.feature.auth.data.remote.ChangePasswordRequestDto
import com.example.studymind_frontend.feature.auth.data.remote.LoginRequestDto
import com.example.studymind_frontend.feature.auth.data.remote.RegisterRequestDto
import com.example.studymind_frontend.feature.auth.data.remote.UpdateProfileRequestDto
import com.example.studymind_frontend.feature.auth.data.remote.UserApi
import com.example.studymind_frontend.feature.auth.data.remote.UserResponseDto
import com.example.studymind_frontend.feature.auth.domain.model.LogoutOutcome
import com.example.studymind_frontend.feature.auth.domain.model.SessionCheckResult
import com.example.studymind_frontend.feature.auth.domain.model.UserProfile
import com.example.studymind_frontend.feature.auth.domain.model.UserRole
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authApi: AuthApi,
    private val userApi: UserApi,
    private val authRefreshApi: AuthRefreshApi,
    private val sessionManager: SessionManager,
    private val dispatchers: DispatcherProvider,
    private val json: Json
) : AuthRepository {

    override suspend fun checkAndRestoreSession(): SessionCheckResult = withContext(dispatchers.io) {
        if (!sessionManager.hasStoredSession()) {
            return@withContext SessionCheckResult.Unauthenticated
        }

        // GET /api/v1/users/me triggers OkHttp TokenAuthenticator -> POST /api/v1/auth/refresh
        // automatically if the stored access token has expired.
        when (val result = getCurrentUser()) {
            is AppResult.Success -> {
                sessionManager.onUserIdentified(result.data.id)
                SessionCheckResult.Authenticated(result.data)
            }
            is AppResult.Error -> {
                val error = result.error
                if (error is AppError.Api && (error.httpStatus == 401 || error.httpStatus == 403)) {
                    // TokenAuthenticator already clears session on refresh 401/403;
                    // ensure cleanup if 401 came without triggering refresh.
                    if (sessionManager.hasStoredSession()) {
                        val reason = if (error.errorCode == ApiErrorCode.ACCOUNT_INACTIVE) {
                            SessionTerminationReason.ACCOUNT_INACTIVE
                        } else {
                            SessionTerminationReason.TOKEN_EXPIRED
                        }
                        sessionManager.clearSession(reason)
                    }
                    SessionCheckResult.Unauthenticated
                } else {
                    // Keep tokens intact on transient offline / timeout / 5xx errors so the user can retry.
                    SessionCheckResult.TransientFailure(UiErrorMapper.map(error).message)
                }
            }
        }
    }

    override suspend fun login(email: String, password: String): AppResult<AuthTokens> =
        withContext(dispatchers.io) {
            val loginResult = safeApiCall(json) {
                authApi.login(
                    LoginRequestDto(
                        email = email.trim(),
                        password = password
                    )
                )
            }.map { dto ->
                AuthTokens(
                    accessToken = dto.accessToken,
                    refreshToken = dto.refreshToken,
                    tokenType = dto.tokenType,
                    expiresInSeconds = dto.expiresIn
                )
            }

            if (loginResult is AppResult.Success) {
                sessionManager.onLoginSuccess(loginResult.data)
                // Best-effort profile identification so switching accounts immediately purges prior PDF caches.
                when (val profileResult = getCurrentUser()) {
                    is AppResult.Success -> sessionManager.onUserIdentified(profileResult.data.id)
                    is AppResult.Error -> Unit
                }
            }

            loginResult
        }

    override suspend fun register(
        fullName: String,
        email: String,
        password: String
    ): AppResult<UserProfile> = withContext(dispatchers.io) {
        safeApiCall(json) {
            authApi.register(
                RegisterRequestDto(
                    fullName = fullName.trim(),
                    email = email.trim(),
                    password = password
                )
            )
        }.map { it.toDomain() }
    }

    override suspend fun getCurrentUser(): AppResult<UserProfile> = withContext(dispatchers.io) {
        safeApiCall(json) {
            userApi.getProfile()
        }.map { it.toDomain() }
    }

    override suspend fun updateProfile(fullName: String): AppResult<UserProfile> =
        withContext(dispatchers.io) {
            safeApiCall(json) {
                userApi.updateProfile(
                    UpdateProfileRequestDto(fullName = fullName.trim())
                )
            }.map { it.toDomain() }
        }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val result = safeEmptyApiCall(json) {
            authApi.changePassword(
                ChangePasswordRequestDto(
                    currentPassword = currentPassword,
                    newPassword = newPassword
                )
            )
        }
        if (result is AppResult.Success) {
            // Backend revokes all active refresh tokens across devices upon 204 No Content.
            // Immediately wipe local tokens, PDF cache, in-flight requests, and force re-login.
            withContext(NonCancellable) {
                sessionManager.clearSession(SessionTerminationReason.PASSWORD_CHANGED)
            }
        }
        result
    }

    override suspend fun logout(): LogoutOutcome = withContext(dispatchers.io) {
        val refreshToken = sessionManager.getRefreshToken()
        var serverRevoked = true
        var serverErrorMessage: String? = null

        try {
            if (!refreshToken.isNullOrBlank()) {
                when (val result = safeEmptyApiCall(json) {
                    authApi.logout(RefreshTokenRequestDto(refreshToken))
                }) {
                    is AppResult.Success -> {
                        serverRevoked = true
                    }
                    is AppResult.Error -> {
                        serverRevoked = false
                        serverErrorMessage = UiErrorMapper.map(result.error).message
                    }
                }
            }
        } finally {
            // Always terminate the local session (tokens, PDF cache, in-flight calls) even if
            // server-side revocation fails or the network is offline.
            val reason = if (serverRevoked) {
                SessionTerminationReason.USER_LOGOUT
            } else {
                SessionTerminationReason.USER_LOGOUT_SERVER_UNREACHABLE
            }
            withContext(NonCancellable) {
                sessionManager.clearSession(reason)
            }
        }

        LogoutOutcome(
            serverRevoked = serverRevoked,
            serverErrorMessage = serverErrorMessage
        )
    }

    override suspend fun refreshSession(): AppResult<AuthTokens> = withContext(dispatchers.io) {
        val currentRefreshToken = sessionManager.getRefreshToken()
            ?: return@withContext AppResult.Error(
                AppError.Api(
                    httpStatus = 401,
                    errorCode = ApiErrorCode.TOKEN_INVALID,
                    rawCode = ApiErrorCode.TOKEN_INVALID.code,
                    rawMessage = "No stored refresh token"
                )
            )

        try {
            val response = authRefreshApi.refresh(RefreshTokenRequestDto(currentRefreshToken)).execute()
            if (response.isSuccessful) {
                val body = response.body()
                val dto = body?.data
                if (body != null && body.success && dto != null) {
                    val rotated = AuthTokens(
                        accessToken = dto.accessToken,
                        refreshToken = dto.refreshToken,
                        tokenType = dto.tokenType,
                        expiresInSeconds = dto.expiresIn
                    )
                    sessionManager.onLoginSuccess(rotated)
                    AppResult.Success(rotated)
                } else {
                    AppResult.Error(
                        AppError.Api(
                            httpStatus = response.code(),
                            errorCode = ApiErrorCode.INTERNAL_SERVER_ERROR,
                            rawCode = null,
                            rawMessage = body?.message ?: "Empty refresh payload"
                        )
                    )
                }
            } else {
                val apiError = parseErrorResponse(response, json)
                if (apiError.httpStatus == 400 || apiError.httpStatus == 401 || apiError.httpStatus == 403) {
                    val reason = if (apiError.errorCode == ApiErrorCode.ACCOUNT_INACTIVE) {
                        SessionTerminationReason.ACCOUNT_INACTIVE
                    } else {
                        SessionTerminationReason.TOKEN_EXPIRED
                    }
                    sessionManager.clearSession(reason)
                }
                AppResult.Error(apiError)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ste: SocketTimeoutException) {
            AppResult.Error(AppError.Timeout(rawMessage = ste.message, cause = ste))
        } catch (ioe: IOException) {
            AppResult.Error(AppError.Network(rawMessage = ioe.message, cause = ioe))
        } catch (t: Throwable) {
            AppResult.Error(AppError.Unknown(rawMessage = t.message, cause = t))
        }
    }

    private fun UserResponseDto.toDomain(): UserProfile = UserProfile(
        id = id,
        fullName = fullName,
        email = email,
        role = UserRole.fromRaw(role),
        isActive = isActive,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
