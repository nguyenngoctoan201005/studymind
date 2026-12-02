package com.example.studymind_frontend.feature.auth.domain.model

enum class UserRole {
    USER,
    ADMIN;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: USER
    }
}

data class UserProfile(
    val id: String,
    val fullName: String,
    val email: String,
    val role: UserRole,
    val isActive: Boolean,
    val createdAt: String,
    val updatedAt: String
)

sealed interface SessionCheckResult {
    data class Authenticated(val user: UserProfile) : SessionCheckResult
    data object Unauthenticated : SessionCheckResult
    data class TransientFailure(val message: String) : SessionCheckResult
}

data class LogoutOutcome(
    val serverRevoked: Boolean,
    val serverErrorMessage: String? = null
)
