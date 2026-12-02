package com.example.studymind_frontend.core.network

import com.example.studymind_frontend.core.common.ApiErrorCode
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.core.security.SessionManager
import com.example.studymind_frontend.core.security.SessionTerminationReason
import com.example.studymind_frontend.core.security.TokenStorage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles HTTP 401 challenges via Backend Refresh Token Rotation (POST /api/v1/auth/refresh).
 *
 * Safeguards:
 * - Serializes concurrent 401s behind a single [Mutex] so only one refresh request is sent.
 * - Reuses newly rotated tokens for queued requests that failed with the stale token.
 * - Caps retry attempts ([MAX_AUTH_ATTEMPTS]) and skips public auth endpoints to prevent loops.
 * - Clears tokens and PDF cache only on definitive auth rejection (401/403), not on transient offline errors.
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val tokenStorage: TokenStorage,
    private val sessionManager: SessionManager,
    private val authRefreshApi: AuthRefreshApi,
    private val json: Json
) : Authenticator {

    private val refreshMutex = Mutex()

    override fun authenticate(route: Route?, response: Response): Request? {
        val originalRequest = response.request

        if (PublicEndpoints.isPublic(originalRequest.url)) {
            return null
        }

        if (responseCount(response) >= MAX_AUTH_ATTEMPTS) {
            return null
        }

        val failedBearerToken = extractBearerToken(originalRequest.header(AuthInterceptor.HEADER_AUTHORIZATION))
            ?: return null

        return runBlocking {
            refreshMutex.withLock {
                val currentTokens = tokenStorage.getTokens() ?: return@withLock null

                // Another concurrent request already rotated the token; retry with the fresh one.
                if (currentTokens.accessToken != failedBearerToken) {
                    return@withLock originalRequest.newBuilder()
                        .header(
                            AuthInterceptor.HEADER_AUTHORIZATION,
                            "${currentTokens.tokenType} ${currentTokens.accessToken}"
                        )
                        .build()
                }

                if (currentTokens.refreshToken.isBlank()) {
                    sessionManager.clearSession(SessionTerminationReason.TOKEN_EXPIRED)
                    return@withLock null
                }

                val refreshCallResult = runCatching {
                    authRefreshApi.refresh(RefreshTokenRequestDto(currentTokens.refreshToken)).execute()
                }.getOrNull() ?: return@withLock null // Network/IO failure: keep session, let caller show retry

                if (refreshCallResult.isSuccessful) {
                    val body = refreshCallResult.body()
                    val rotated = body?.data
                    if (body != null && body.success && rotated != null) {
                        val updatedTokens = AuthTokens(
                            accessToken = rotated.accessToken,
                            refreshToken = rotated.refreshToken,
                            tokenType = rotated.tokenType,
                            expiresInSeconds = rotated.expiresIn
                        )
                        tokenStorage.saveTokens(updatedTokens)
                        return@withLock originalRequest.newBuilder()
                            .header(
                                AuthInterceptor.HEADER_AUTHORIZATION,
                                "${updatedTokens.tokenType} ${updatedTokens.accessToken}"
                            )
                            .build()
                    }
                }

                val httpCode = refreshCallResult.code()
                if (httpCode == 400 || httpCode == 401 || httpCode == 403) {
                    val errorCode = parseRefreshErrorCode(refreshCallResult.errorBody()?.string())
                    val reason = if (errorCode == ApiErrorCode.ACCOUNT_INACTIVE) {
                        SessionTerminationReason.ACCOUNT_INACTIVE
                    } else {
                        SessionTerminationReason.TOKEN_EXPIRED
                    }
                    sessionManager.clearSession(reason)
                }

                null
            }
        }
    }

    private fun parseRefreshErrorCode(rawErrorBody: String?): ApiErrorCode {
        if (rawErrorBody.isNullOrBlank()) return ApiErrorCode.UNAUTHORIZED
        val dto = runCatching { json.decodeFromString<ErrorResponseDto>(rawErrorBody) }.getOrNull()
        return ApiErrorCode.fromCode(dto?.code)
    }

    private fun extractBearerToken(headerValue: String?): String? {
        if (headerValue.isNullOrBlank()) return null
        val parts = headerValue.trim().split(' ', limit = 2)
        if (parts.size != 2 || !parts[0].equals("Bearer", ignoreCase = true)) return null
        return parts[1].trim().takeIf { it.isNotEmpty() }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    companion object {
        private const val MAX_AUTH_ATTEMPTS = 2
    }
}
