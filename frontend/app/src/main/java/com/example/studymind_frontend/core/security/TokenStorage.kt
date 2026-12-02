package com.example.studymind_frontend.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String = "Bearer",
    val expiresInSeconds: Long = 900L
) {
    override fun toString(): String =
        "AuthTokens(tokenType='$tokenType', expiresInSeconds=$expiresInSeconds, accessToken='[REDACTED]', refreshToken='[REDACTED]')"
}

interface TokenStorage {
    suspend fun getTokens(): AuthTokens?
    suspend fun getAccessToken(): String?
    suspend fun getRefreshToken(): String?
    suspend fun getActiveUserId(): String?
    suspend fun saveTokens(tokens: AuthTokens, userId: String? = null)
    suspend fun setActiveUserId(userId: String)
    suspend fun clear()
}

/**
 * Stores access/refresh tokens encrypted via [CryptoManager] inside Preferences DataStore,
 * with a synchronized in-memory cache to minimize disk reads on every HTTP request.
 */
class EncryptedDataStoreTokenStorage(
    private val dataStore: DataStore<Preferences>,
    private val cryptoManager: CryptoManager
) : TokenStorage {

    private val mutex = Mutex()
    private var hydrated = false
    private var cachedTokens: AuthTokens? = null
    private var cachedUserId: String? = null

    override suspend fun getTokens(): AuthTokens? = mutex.withLock {
        ensureHydratedLocked()
        cachedTokens
    }

    override suspend fun getAccessToken(): String? = getTokens()?.accessToken

    override suspend fun getRefreshToken(): String? = getTokens()?.refreshToken

    override suspend fun getActiveUserId(): String? = mutex.withLock {
        ensureHydratedLocked()
        cachedUserId
    }

    override suspend fun saveTokens(tokens: AuthTokens, userId: String?) = mutex.withLock {
        val encryptedAccess = cryptoManager.encrypt(tokens.accessToken)
        val encryptedRefresh = cryptoManager.encrypt(tokens.refreshToken)

        dataStore.edit { prefs ->
            prefs[KEY_ACCESS_TOKEN] = encryptedAccess
            prefs[KEY_REFRESH_TOKEN] = encryptedRefresh
            prefs[KEY_TOKEN_TYPE] = tokens.tokenType
            prefs[KEY_EXPIRES_IN] = tokens.expiresInSeconds
            if (userId != null) {
                prefs[KEY_ACTIVE_USER_ID] = userId
            }
        }

        cachedTokens = tokens
        if (userId != null) {
            cachedUserId = userId
        }
        hydrated = true
    }

    override suspend fun setActiveUserId(userId: String) = mutex.withLock {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_USER_ID] = userId
        }
        cachedUserId = userId
        hydrated = true
    }

    override suspend fun clear() = mutex.withLock {
        dataStore.edit { it.clear() }
        cachedTokens = null
        cachedUserId = null
        hydrated = true
    }

    private suspend fun ensureHydratedLocked() {
        if (hydrated) return
        val prefs = dataStore.data.first()
        val encAccess = prefs[KEY_ACCESS_TOKEN]
        val encRefresh = prefs[KEY_REFRESH_TOKEN]

        val access = encAccess?.let(cryptoManager::decrypt)
        val refresh = encRefresh?.let(cryptoManager::decrypt)

        cachedTokens = if (!access.isNullOrBlank() && !refresh.isNullOrBlank()) {
            AuthTokens(
                accessToken = access,
                refreshToken = refresh,
                tokenType = prefs[KEY_TOKEN_TYPE] ?: "Bearer",
                expiresInSeconds = prefs[KEY_EXPIRES_IN] ?: 900L
            )
        } else {
            null
        }
        cachedUserId = prefs[KEY_ACTIVE_USER_ID]
        hydrated = true
    }

    companion object {
        const val DATASTORE_FILE_NAME = "studymind_secure_auth"

        private val KEY_ACCESS_TOKEN = stringPreferencesKey("enc_access_token")
        private val KEY_REFRESH_TOKEN = stringPreferencesKey("enc_refresh_token")
        private val KEY_TOKEN_TYPE = stringPreferencesKey("token_type")
        private val KEY_EXPIRES_IN = longPreferencesKey("expires_in")
        private val KEY_ACTIVE_USER_ID = stringPreferencesKey("active_user_id")
    }
}
