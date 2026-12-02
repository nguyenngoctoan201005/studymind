package com.example.studymind_frontend.feature.auth.domain.repository

import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.security.AuthTokens
import com.example.studymind_frontend.feature.auth.domain.model.LogoutOutcome
import com.example.studymind_frontend.feature.auth.domain.model.SessionCheckResult
import com.example.studymind_frontend.feature.auth.domain.model.UserProfile

interface AuthRepository {
    suspend fun checkAndRestoreSession(): SessionCheckResult
    suspend fun login(email: String, password: String): AppResult<AuthTokens>
    suspend fun register(fullName: String, email: String, password: String): AppResult<UserProfile>
    suspend fun getCurrentUser(): AppResult<UserProfile>
    suspend fun updateProfile(fullName: String): AppResult<UserProfile>
    suspend fun changePassword(currentPassword: String, newPassword: String): AppResult<Unit>
    suspend fun logout(): LogoutOutcome
    suspend fun refreshSession(): AppResult<AuthTokens>
}
