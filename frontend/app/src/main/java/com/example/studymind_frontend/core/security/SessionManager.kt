package com.example.studymind_frontend.core.security

import com.example.studymind_frontend.core.storage.PdfCacheManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

enum class SessionTerminationReason {
    TOKEN_EXPIRED,
    ACCOUNT_INACTIVE,
    USER_LOGOUT,
    USER_LOGOUT_SERVER_UNREACHABLE,
    PASSWORD_CHANGED
}

sealed interface SessionEvent {
    data class Terminated(val reason: SessionTerminationReason) : SessionEvent
}

/**
 * Coordinates authentication tokens, active user identity, in-flight request cancellation,
 * and session-scoped caches.
 * Guarantees that PDF caches, tokens, and account-bound requests are cleaned on logout,
 * password change, expiry, or account switch.
 */
@Singleton
class SessionManager @Inject constructor(
    private val tokenStorage: TokenStorage,
    private val pdfCacheManager: PdfCacheManager
) {
    private val mutex = Mutex()
    private val cleanupHooks = CopyOnWriteArrayList<() -> Unit>()

    private val _sessionEvents = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 1)
    val sessionEvents: SharedFlow<SessionEvent> = _sessionEvents.asSharedFlow()

    /**
     * Registers a lightweight synchronous cleanup hook (e.g. canceling OkHttp dispatchers)
     * executed whenever the active session is cleared or switched to another account.
     */
    fun registerCleanupHook(hook: () -> Unit) {
        cleanupHooks.add(hook)
    }

    suspend fun hasStoredSession(): Boolean = tokenStorage.getTokens() != null

    suspend fun getRefreshToken(): String? = tokenStorage.getRefreshToken()

    suspend fun onLoginSuccess(tokens: AuthTokens, userId: String? = null) = mutex.withLock {
        val previousUserId = tokenStorage.getActiveUserId()
        if (userId != null && previousUserId != null && previousUserId != userId) {
            pdfCacheManager.clearAll()
            runCleanupHooks()
        }
        tokenStorage.saveTokens(tokens = tokens, userId = userId)
    }

    suspend fun onUserIdentified(userId: String) = mutex.withLock {
        val previousUserId = tokenStorage.getActiveUserId()
        if (previousUserId != null && previousUserId != userId) {
            pdfCacheManager.clearAll()
            runCleanupHooks()
        }
        tokenStorage.setActiveUserId(userId)
    }

    suspend fun clearSession(reason: SessionTerminationReason) = mutex.withLock {
        tokenStorage.clear()
        pdfCacheManager.clearAll()
        runCleanupHooks()
        _sessionEvents.tryEmit(SessionEvent.Terminated(reason))
    }

    private fun runCleanupHooks() {
        cleanupHooks.forEach { hook ->
            runCatching { hook() }
        }
    }
}
